package no.nav.etterlatte.lokal

import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.PlainJWT
import io.getunleash.UnleashContext
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.auth.AuthenticationContext
import io.ktor.server.auth.AuthenticationFailedCause
import io.ktor.server.auth.AuthenticationProvider
import io.ktor.server.auth.authenticate
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.mockk.coEvery
import io.mockk.mockk
import no.nav.etterlatte.BehandlingOpprettetGjenny
import no.nav.etterlatte.DataSourceBuilder
import no.nav.etterlatte.JournalpostSkrevet
import no.nav.etterlatte.SoeknadPubliserer
import no.nav.etterlatte.UtkastPubliserer
import no.nav.etterlatte.adressebeskyttelse.AdressebeskyttelseService
import no.nav.etterlatte.apiModule
import no.nav.etterlatte.funksjonsbrytere.FeatureToggle
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleProperties
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.kafka.TestProdusent
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.libs.utils.database.toList
import no.nav.etterlatte.soeknad.SoeknadService
import no.nav.etterlatte.soeknad.soknadApi
import no.nav.etterlatte.vedlegg.MinneVedleggLager
import no.nav.etterlatte.vedlegg.VedleggKonfig
import no.nav.etterlatte.vedlegg.VedleggKontekst
import no.nav.etterlatte.vedlegg.VedleggToggle
import no.nav.etterlatte.vedlegg.vedleggApi
import no.nav.security.token.support.core.context.TokenValidationContext
import no.nav.security.token.support.core.jwt.JwtToken
import no.nav.security.token.support.v3.TokenValidationContextPrincipal
import org.slf4j.LoggerFactory
import org.testcontainers.containers.PostgreSQLContainer
import soeknad.PostgresSoeknadRepository
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource

/**
 * Kjører innsendt-soeknad med vedleggsmodulen lokalt: ekte API, filkontroll, PDF-konvertering og Postgres,
 * mens ClamAV, bucketen, Kafka, Unleash og innlogging er byttet ut. Start med
 * `./gradlew :apps:innsendt-soeknad:runLokalt`. Se «Kjøre lokalt» i appens README.
 *
 * Tokens valideres ikke lokalt. Koden ligger i test-kildene og kommer aldri med i appens jar.
 */
private val logger = LoggerFactory.getLogger("LokalVedlegg")

fun main() {
    check(System.getenv("NAIS_CLUSTER_NAME") == null) { "Lokal kjøring skal aldri startes på Nais" }
    val port = System.getenv("LOKAL_PORT")?.toInt() ?: 8080
    val baseUrl = "http://localhost:$port"

    val dataSource = startDatabase()
    val db = PostgresSoeknadRepository.using(dataSource)

    val rapid = TestRapid()
    JournalpostSkrevet(rapid, db)
    BehandlingOpprettetGjenny(rapid, db)

    val adressebeskyttelse =
        mockk<AdressebeskyttelseService>().apply {
            coEvery { hentGradering(any(), any()) } returns emptyMap()
        }
    val service = SoeknadService(db, UtkastPubliserer(TestProdusent(), baseUrl), adressebeskyttelse)

    // Lager i minnet og fake ClamAV. Filene forsvinner når appen stopper.
    val clamav = LokalClamAv()
    val toggles = LokaleToggles()
    val vedlegg =
        VedleggKontekst(
            konfig =
                VedleggKonfig(
                    bucket = "lokal-vedlegg",
                    clamavUrl = "$baseUrl/fake/clamav/api/v2/scan",
                    unleash = FeatureToggleProperties("innsendt-soeknad", "http://ikke-i-bruk", "lokal"),
                ),
            soeknader = db,
            toggles = toggles,
            lager = MinneVedleggLager(),
        )

    embeddedServer(CIO, port = port) {
        apiModule(autentisering = { register(UsignerteTokens()) }) {
            authenticate {
                soknadApi(service)
                vedleggApi(vedlegg.service, vedlegg.grenser)
            }
            clamav.routes(this)
            lokalApi(LokalApi(db, dataSource, rapid, toggles, clamav))
        }
        skrivVeiledning(baseUrl)
    }.start(wait = true)
}

private fun startDatabase(): DataSource {
    val jdbcUrl =
        System.getenv("LOKAL_DB_JDBC_URL") ?: PostgreSQLContainer<Nothing>("postgres:18").run {
            start()
            // Med TESTCONTAINERS_RYUK_DISABLED rydder ingen opp etter oss, så containeren stoppes ved avslutning.
            Runtime.getRuntime().addShutdownHook(Thread { stop() })
            withUrlParam("user", username)
            withUrlParam("password", password)
            jdbcUrl
        }
    logger.info("Bruker database $jdbcUrl")
    return DataSourceBuilder(mapOf("DB_JDBC_URL" to jdbcUrl)).also { it.migrate() }.dataSource
}

internal class LokaleToggles : FeatureToggleService {
    @Volatile var vedlegg = true

    override fun isEnabled(
        toggleId: FeatureToggle,
        defaultValue: Boolean,
        context: UnleashContext?,
    ) = when (toggleId) {
        VedleggToggle.UTVIDET_OMS_VEDLEGG -> vedlegg
        else -> defaultValue
    }
}

/** Godtar usignerte tokens og legger dem på issueren de oppgir. Bare for lokal kjøring. */
private class UsignerteTokens : AuthenticationProvider(object : Config(null) {}) {
    override suspend fun onAuthenticate(context: AuthenticationContext) {
        val jwt =
            context.call.request.headers[HttpHeaders.Authorization]
                ?.removePrefix("Bearer ")
                ?.trim()
                ?.let { runCatching { JwtToken(it) }.getOrNull() }
        if (jwt == null) {
            // Som token-support: manglende eller uleselig token gir 401.
            context.challenge("lokal", AuthenticationFailedCause.NoCredentials) { challenge, call ->
                call.respond(HttpStatusCode.Unauthorized)
                challenge.complete()
            }
            return
        }
        context.principal(TokenValidationContextPrincipal(TokenValidationContext(mapOf(jwt.issuer to jwt))))
    }
}

fun innbyggertoken(fnr: String): String =
    PlainJWT(
        JWTClaimsSet
            .Builder()
            .issuer("tokenx")
            .claim("pid", fnr)
            .build(),
    ).serialize()

/** Syntetiske fødselsnumre (måned + 80) med gyldige kontrollsifre. De tilhører ingen ekte personer. */
object SyntetiskeFnr {
    private val teller = AtomicInteger(0)

    fun neste(): Foedselsnummer {
        while (true) {
            val n = teller.getAndIncrement()
            val dag = 1 + (n / 400) % 28
            val individ = 100 + n % 400
            val base = "%02d%02d%02d%03d".format(dag, 81, 80, individ)
            val d = base.map { it.digitToInt() }
            val k1 = kontrollsiffer(intArrayOf(3, 7, 6, 1, 8, 9, 4, 5, 2), d)
            val k2 = kontrollsiffer(intArrayOf(5, 4, 3, 2, 7, 6, 5, 4, 3, 2), d + k1)
            if (k1 < 10 && k2 < 10) return Foedselsnummer.of("$base$k1$k2")
        }
    }

    private fun kontrollsiffer(
        vekter: IntArray,
        sifre: List<Int>,
    ) = (11 - vekter.zip(sifre).sumOf { (v, s) -> v * s } % 11) % 11
}

internal class LokalApi(
    val db: PostgresSoeknadRepository,
    val dataSource: DataSource,
    val rapid: TestRapid,
    val toggles: LokaleToggles,
    val clamav: LokalClamAv,
) {
    private val publiserer = SoeknadPubliserer(rapid, db)

    /** Vedleggsradene på søknaden, også de som er markert for sletting. Uten filnavn. */
    fun vedlegg(soeknadId: Long): List<Map<String, Any?>> =
        dataSource.connection.use { c ->
            c
                .prepareStatement(
                    "SELECT id, status, dokumenttype, stoerrelse, antall_sider, opprettet, innsendt, skal_slettes " +
                        "FROM vedlegg WHERE soeknad_id = ? ORDER BY opprettet, id",
                ).apply { setLong(1, soeknadId) }
                .executeQuery()
                .toList {
                    mapOf(
                        "id" to getString("id"),
                        "status" to getString("status"),
                        "dokumenttype" to getString("dokumenttype"),
                        "stoerrelse" to getInt("stoerrelse"),
                        "antallSider" to getInt("antall_sider"),
                        "opprettet" to getTimestamp("opprettet").toInstant(),
                        "innsendt" to getTimestamp("innsendt")?.toInstant(),
                        "skalSlettes" to getTimestamp("skal_slettes")?.toInstant(),
                    )
                }
        }

    /** Det `PubliserTilstandJobb` gjør hvert tiende minutt, uten leader election. */
    fun kjoerTilstandsjobb(): Map<String, Any> {
        val slettet = db.slettArkiverteSoeknader()
        val utgaatt = db.slettUtgaatteKladder().map { it.id }
        val publisert = db.usendteSoeknader().onEach { publiserer.publiser(it) }.map { it.id }
        return mapOf("slettetInnhold" to slettet, "slettedeKladder" to utgaatt, "publisertTilKafka" to publisert)
    }

    fun rapidmeldinger() = (0 until rapid.inspektør.size).map { rapid.inspektør.message(it) }
}

private fun Route.lokalApi(api: LokalApi) {
    route("/lokal") {
        get("/vedlegg/{soeknadId}") { call.respond(api.vedlegg(call.parameters["soeknadId"]!!.toLong())) }

        post("/toggle") {
            api.toggles.vedlegg = call.request.queryParameters["paa"] != "false"
            call.respond(mapOf("vedlegg" to api.toggles.vedlegg))
        }

        post("/feil/clamav") {
            api.clamav.planleggFeil(call.request.queryParameters["antall"]?.toInt() ?: 1)
            call.respond(mapOf("clamavFeil" to api.clamav.antallPlanlagteFeil()))
        }
        delete("/feil") {
            api.clamav.fjernFeil()
            call.respond(HttpStatusCode.NoContent)
        }

        get("/rapid") { call.respond(api.rapidmeldinger()) }
        post("/rapid") {
            api.rapid.sendTestMessage(call.receiveText())
            call.respond(HttpStatusCode.Accepted)
        }
        post("/tilstandsjobb") { call.respond(api.kjoerTilstandsjobb()) }

        get("/tokens") { call.respond(mapOf("innbygger" to innbyggertoken(SyntetiskeFnr.neste().value))) }
    }
}

private fun Application.skrivVeiledning(baseUrl: String) {
    logger.info(
        """
        |
        |==== innsendt-soeknad med vedlegg kjører lokalt på $baseUrl ====
        |Token:          curl -s $baseUrl/lokal/tokens
        |Vedlegg:        se «Kjøre lokalt» i README.md (kladd først, deretter POST /api/vedlegg)
        |ClamAV nede:    curl -s -X POST '$baseUrl/lokal/feil/clamav?antall=1'
        |Toggle av:      curl -s -X POST '$baseUrl/lokal/toggle?paa=false'
        |
        """.trimMargin(),
    )
}