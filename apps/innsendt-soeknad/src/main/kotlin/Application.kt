package no.nav.etterlatte

import io.ktor.serialization.jackson3.jackson
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.AuthenticationConfig
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.routing.IgnoreTrailingSlash
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.routing
import no.nav.etterlatte.internal.metricsApi
import no.nav.etterlatte.internal.selftestApi
import no.nav.etterlatte.jobs.PubliserMetrikkerJobb
import no.nav.etterlatte.jobs.PubliserTilstandJobb
import no.nav.etterlatte.kodeverk.kodeverkApi
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.libs.utils.logging.CORRELATION_ID
import no.nav.etterlatte.libs.utils.logging.X_CORRELATION_ID
import no.nav.etterlatte.mottak.admin.ADMIN_AUTH
import no.nav.etterlatte.mottak.admin.azureAdminTokenConfig
import no.nav.etterlatte.mottak.admin.prosesseringAdminApi
import no.nav.etterlatte.person.personApi
import no.nav.etterlatte.sak.sak
import no.nav.etterlatte.soeknad.soknadApi
import no.nav.etterlatte.vedlegg.vedleggApi
import no.nav.helse.rapids_rivers.RapidApplication
import no.nav.security.token.support.v3.TokenValidationContextPrincipal
import no.nav.security.token.support.v3.tokenValidationSupport
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.cfg.EnumFeature
import java.util.Timer
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

val sikkerLogg: Logger = LoggerFactory.getLogger("sikkerLogg")

fun main() {
    val env =
        System.getenv().toMutableMap().apply {
            put("KAFKA_CONSUMER_GROUP_ID", get("NAIS_APP_NAME")!!.replace("-", ""))
        }

    val context = ApplicationContext(env)
    with(context) {
        RapidApplication
            .create(
                env = env,
                builder = {
                    withKtorModule {
                        soeknadMottak?.prosessering?.installer(this)
                        apiModule(context) {
                            metricsApi()
                            selftestApi()
                            authenticate {
                                securityMediator.autentiser(this)
                                personApi(personService)
                                kodeverkApi(kodeverkService)
                                soknadApi(soeknadService)
                                sak(sakService)
                                vedlegg?.let { vedleggApi(it.service, it.grenser) }
                            }
                            soeknadMottak?.let {
                                prosesseringAdminApi(it.adminDao, it.konfig.prosesseringRolleGruppe, it.konfig.node)
                            }
                        }
                    }.build {
                        datasourceBuilder.migrate()
                    }.also { rapidConnection ->
                        rapid = rapidConnection
                        JournalpostSkrevet(rapidConnection, db)
                        BehandlingOpprettetGjenny(rapidConnection, db)

                        PubliserTilstandJobb(db, SoeknadPubliserer(rapidConnection, db), utkastPubliserer)
                            .schedule()
                            .addShutdownHook()

                        PubliserMetrikkerJobb(db)
                            .schedule()
                            .addShutdownHook()

                        vedlegg
                            ?.opprydding
                            ?.schedule()
                            ?.addShutdownHook()
                    }
                },
            ).start()
    }
}

fun RoutingContext.fnrFromToken() =
    call
        .principal<TokenValidationContextPrincipal>()
        ?.context
        ?.firstValidToken
        ?.jwtTokenClaims
        ?.get("pid")!!
        .toString()
        .let { Foedselsnummer.of(it) }

fun Application.apiModule(
    context: ApplicationContext,
    routes: Route.() -> Unit,
) = apiModule(
    autentisering = {
        tokenValidationSupport(config = context.hoconApplicationConfig)
        context.soeknadMottak?.konfig?.let {
            tokenValidationSupport(
                name = ADMIN_AUTH,
                config = azureAdminTokenConfig(it.azureWellKnownUrl, it.azureClientId),
            )
        }
    },
    routes = routes,
)

/** Felles oppsett for appen. Autentiseringen er skilt ut, slik at lokal kjøring kan bruke falske tokens. */
fun Application.apiModule(
    autentisering: AuthenticationConfig.() -> Unit,
    routes: Route.() -> Unit,
) {
    install(Authentication) { autentisering() }

    install(ContentNegotiation) {
        jackson {
            enable(EnumFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL)
            disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
        }
    }
    install(IgnoreTrailingSlash)
    install(CallLogging) {
        level = Level.INFO
        disableDefaultColors()
        filter { call -> !call.request.path().matches(Regex(".*/isready|.*/isalive|.*/metrics")) }
        mdc(CORRELATION_ID) { call -> call.request.header(X_CORRELATION_ID) ?: UUID.randomUUID().toString() }
    }

    routing {
        routes()
    }
}

val shuttingDown: AtomicBoolean = AtomicBoolean(false)

private fun Timer.addShutdownHook() =
    Runtime.getRuntime().addShutdownHook(
        Thread {
            shuttingDown.set(true)
            this.cancel()
        },
    )