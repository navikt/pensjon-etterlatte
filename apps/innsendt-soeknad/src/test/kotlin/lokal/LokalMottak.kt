package no.nav.etterlatte.lokal

import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.PlainJWT
import efterlatte.prosessering.RetryPolicy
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
import kotlinx.coroutines.runBlocking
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
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadRequest
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadType
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.libs.utils.database.toList
import no.nav.etterlatte.libs.utils.test.InnsendtSoeknadFixtures
import no.nav.etterlatte.mottak.MottakKonfig
import no.nav.etterlatte.mottak.MottakToggle
import no.nav.etterlatte.mottak.SoeknadMottakDao
import no.nav.etterlatte.mottak.SoeknadMottakKontekst
import no.nav.etterlatte.mottak.admin.ADMIN_AUTH
import no.nav.etterlatte.mottak.admin.AZURE_ISSUER
import no.nav.etterlatte.mottak.admin.prosesseringAdminApi
import no.nav.etterlatte.mottak.httpClientUtenAutentisering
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Kjører innsendt-soeknad med søknadsmottaket lokalt: ekte motor, tasks, admin-API og Postgres, mens
 * Gjenny, dokarkiv, Kafka, Unleash og innlogging er byttet ut. Start med `./gradlew :apps:innsendt-soeknad:runLokalt`.
 * Se «Kjøre søknadsmottaket lokalt» i appens README.
 *
 * Tokens valideres ikke lokalt. Koden ligger i test-kildene og kommer aldri med i appens jar.
 */
private val logger = LoggerFactory.getLogger("LokalMottak")

private const val OPERATOERGRUPPE = "lokal-prosessering-rolle"
private const val OPERATOER = "Z990000"

/** Seks forsøk som i dev, men med sekunder i stedet for minutter, slik at STOPPET nås på rundt ett minutt. */
private val LOKAL_RETRY = RetryPolicy(maxAntallFeil = 6, backoff = { 2.seconds * (1 shl (it - 1).coerceIn(0, 4)) })

fun main() {
    check(System.getenv("NAIS_CLUSTER_NAME") == null) { "Lokal kjøring skal aldri startes på Nais" }
    val port = System.getenv("LOKAL_PORT")?.toInt() ?: 8080
    val baseUrl = "http://localhost:$port"

    val dataSource = startDatabase()
    val db = PostgresSoeknadRepository.using(dataSource)

    val rapid = TestRapid()
    JournalpostSkrevet(rapid, db)
    BehandlingOpprettetGjenny(rapid, db)

    val systemer = LokaleSystemer()
    val toggles = LokaleToggles()
    val pdfgenrsUrl = System.getenv("PDFGENRS_URL") ?: "$baseUrl/fake/pdfgen/api/v1/genpdf"
    val mottak =
        SoeknadMottakKontekst(
            konfig =
                MottakKonfig(
                    etterlatteApiUrl = "$baseUrl/fake/etterlatte-api",
                    etterlatteApiScope = "lokal",
                    dokarkivUrl = "$baseUrl/fake/dokarkiv/rest/journalpostapi/v1/journalpost",
                    dokarkivScope = "lokal",
                    pdfgenrsUrl = pdfgenrsUrl,
                    unleash = FeatureToggleProperties("innsendt-soeknad", "http://ikke-i-bruk", "lokal"),
                    prosesseringRolleGruppe = OPERATOERGRUPPE,
                    azureWellKnownUrl = "http://ikke-i-bruk",
                    azureClientId = "innsendt-soeknad",
                    node = "lokal",
                ),
            dataSource = dataSource,
            soeknader = db,
            rapid = { rapid },
            toggles = toggles,
            gjennyHttpClient = httpClientUtenAutentisering(),
            dokarkivHttpClient = httpClientUtenAutentisering(),
            pdfgenHttpClient = httpClientUtenAutentisering(),
            pollIntervall = 500.milliseconds,
            retry = LOKAL_RETRY,
        )

    val adressebeskyttelse =
        mockk<AdressebeskyttelseService>().apply {
            coEvery { hentGradering(any(), any()) } returns
                emptyMap()
        }
    val service = SoeknadService(db, UtkastPubliserer(TestProdusent(), baseUrl), adressebeskyttelse, mottak.starter)

    // Lager i minnet og fake ClamAV. Filene forsvinner når appen stopper.
    val vedlegg =
        VedleggKontekst(
            konfig = VedleggKonfig(bucket = "lokal-vedlegg", clamavUrl = "$baseUrl/fake/clamav/api/v2/scan"),
            soeknader = db,
            toggles = toggles,
            lager = MinneVedleggLager(),
        )

    embeddedServer(CIO, port = port) {
        mottak.prosessering.installer(this)
        apiModule(
            autentisering = {
                register(UsignerteTokens(navn = null))
                register(UsignerteTokens(navn = ADMIN_AUTH))
            },
        ) {
            authenticate {
                soknadApi(service)
                vedleggApi(vedlegg.service, vedlegg.grenser)
            }
            prosesseringAdminApi(mottak.adminDao, OPERATOERGRUPPE, "lokal")
            systemer.routes(this)
            lokalApi(LokalApi(service, db, dataSource, rapid, toggles, systemer))
            // Det `VedleggOppryddingJobb` gjør hvert femte minutt på leader.
            post("/lokal/vedlegg/opprydding") {
                val slettet = vedlegg.opprydding.ryddOpp()
                call.respond(mapOf("slettet" to slettet, "venter" to vedlegg.opprydding.ventende()))
            }
        }
        skrivVeiledning(baseUrl, pdfgenrsUrl)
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
    @Volatile var prosessering = true

    override fun isEnabled(
        toggleId: FeatureToggle,
        defaultValue: Boolean,
        context: UnleashContext?,
    ) = when (toggleId) {
        MottakToggle.UTVIDET_OMS_PROSESSERING -> prosessering
        VedleggToggle.UTVIDET_OMS_VEDLEGG -> true
        else -> defaultValue
    }
}

/** Godtar usignerte tokens og legger dem på issueren de oppgir. Bare for lokal kjøring. */
private class UsignerteTokens(
    navn: String?,
) : AuthenticationProvider(object : Config(navn) {}) {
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

fun operatoertoken(grupper: List<String> = listOf(OPERATOERGRUPPE)): String =
    PlainJWT(
        JWTClaimsSet
            .Builder()
            .issuer(AZURE_ISSUER)
            .claim("NAVident", OPERATOER)
            .claim("groups", grupper)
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
    val service: SoeknadService,
    val db: PostgresSoeknadRepository,
    val dataSource: DataSource,
    val rapid: TestRapid,
    val lokaleToggles: LokaleToggles,
    val systemer: LokaleSystemer,
) {
    val mottakDao = SoeknadMottakDao()
    val publiserer = SoeknadPubliserer(rapid, db)

    fun sendSoeknad(type: SoeknadType): Map<String, Any?> {
        val fnr = SyntetiskeFnr.neste()
        val (soeknad, kilde) =
            when (type) {
                SoeknadType.UTVIDET_OMSTILLINGSSTOENAD -> {
                    InnsendtSoeknadFixtures.utvidetOmstillingsstoenad(innsenderFnr = fnr) to
                        "utvidet-omstillingsstoenad-ui"
                }

                SoeknadType.OMSTILLINGSSTOENAD -> {
                    InnsendtSoeknadFixtures.omstillingsSoeknad(innsenderFnr = fnr) to
                        "omstillingsstoenad-ui"
                }

                SoeknadType.BARNEPENSJON -> {
                    InnsendtSoeknadFixtures.barnepensjon(
                        innsenderFnr = fnr,
                        soekerFnr = SyntetiskeFnr.neste(),
                        soesken = emptyList(),
                    ) to
                        "barnepensjon-ui"
                }
            }
        check(
            runBlocking { service.sendSoeknad(fnr, SoeknadRequest(listOf(soeknad)), kilde) },
        ) { "Søknaden ble ikke lagret" }
        val id = sisteSoeknad(kilde)
        return mapOf("soeknadId" to id, "type" to type, "innsender" to fnr.value, "mottaksflyt" to db.mottaksflyt(id))
    }

    private fun sisteSoeknad(kilde: String): Long =
        dataSource.connection.use { c ->
            c
                .prepareStatement("SELECT max(id) FROM soeknad WHERE kilde = ?")
                .apply { setString(1, kilde) }
                .executeQuery()
                .also { it.next() }
                .getLong(1)
        }

    fun status(id: Long): Map<String, Any?> =
        dataSource.connection.use { c ->
            val soeknad =
                c
                    .prepareStatement("SELECT type, kilde, mottaksflyt, opprettet FROM soeknad WHERE id = ?")
                    .apply { setLong(1, id) }
                    .executeQuery()
                    .toList {
                        mapOf(
                            "type" to getString(1),
                            "kilde" to getString(2),
                            "mottaksflyt" to getString(3),
                            "opprettet" to getTimestamp(4).toInstant(),
                        )
                    }.singleOrNull() ?: return mapOf("feil" to "Fant ikke søknad $id")
            val hendelser =
                c
                    .prepareStatement("SELECT status_id, opprettet FROM hendelse WHERE soeknad_id = ? ORDER BY id")
                    .apply { setLong(1, id) }
                    .executeQuery()
                    .toList { "${getString(1)} ${getTimestamp(2).toInstant()}" }
            val harInnhold =
                c
                    .prepareStatement("SELECT count(*) FROM innhold WHERE soeknad_id = ?")
                    .apply { setLong(1, id) }
                    .executeQuery()
                    .also { it.next() }
                    .getInt(1) == 1
            val tasks =
                c
                    .prepareStatement(
                        "SELECT id, type, status, antall_feil, siste_feilmelding, versjon FROM prosessering_task WHERE payload = ? ORDER BY id",
                    ).apply { setString(1, """{"soeknadId":$id}""") }
                    .executeQuery()
                    .toList {
                        mapOf(
                            "id" to getLong(1),
                            "type" to getString(2),
                            "status" to getString(3),
                            "antallFeil" to getInt(4),
                            "sisteFeilmelding" to getString(5),
                            "versjon" to getLong(6),
                        )
                    }
            soeknad +
                mapOf(
                    "hendelser" to hendelser,
                    "harInnhold" to harInnhold,
                    "mottak" to mottakDao.hent(c, id),
                    "tasks" to tasks,
                )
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
        post("/soeknad") {
            val type =
                call.request.queryParameters["type"]?.let { SoeknadType.valueOf(it) }
                    ?: SoeknadType.UTVIDET_OMSTILLINGSSTOENAD
            call.respond(api.sendSoeknad(type))
        }
        get("/soeknad/{id}") { call.respond(api.status(call.parameters["id"]!!.toLong())) }

        post("/toggle") {
            api.lokaleToggles.prosessering = call.request.queryParameters["paa"] != "false"
            call.respond(mapOf("prosessering" to api.lokaleToggles.prosessering))
        }

        post("/feil/{system}") {
            val system = FakeSystem.valueOf(call.parameters["system"]!!.uppercase().replace("-", "_"))
            val q = call.request.queryParameters
            val feil =
                PlanlagtFeil(
                    gjenstaar = q["antall"]?.toInt() ?: 1,
                    status = q["status"]?.toInt() ?: 500,
                    taptSvar = q["taptSvar"] == "true",
                )
            api.systemer.planleggFeil(system, feil)
            call.respond(mapOf(system.name to feil))
        }
        delete("/feil") {
            api.systemer.fjernFeil()
            call.respond(HttpStatusCode.NoContent)
        }
        post("/ukjent-bruker") {
            api.systemer.tvingUkjentBruker = call.request.queryParameters["paa"] != "false"
            call.respond(mapOf("tvingUkjentBruker" to api.systemer.tvingUkjentBruker))
        }

        get("/rapid") { call.respond(api.rapidmeldinger()) }
        post("/rapid") {
            api.rapid.sendTestMessage(call.receiveText())
            call.respond(HttpStatusCode.Accepted)
        }
        post("/tilstandsjobb") { call.respond(api.kjoerTilstandsjobb()) }

        get("/tokens") {
            call.respond(
                mapOf(
                    "operatoer" to operatoertoken(),
                    "operatoerUtenRolle" to operatoertoken(grupper = emptyList()),
                    "innbygger" to innbyggertoken(SyntetiskeFnr.neste().value),
                ),
            )
        }
    }
}

private fun Application.skrivVeiledning(
    baseUrl: String,
    pdfgenrsUrl: String,
) {
    logger.info(
        """
        |
        |==== Søknadsmottak kjører lokalt på $baseUrl ====
        |PDF: $pdfgenrsUrl${if (pdfgenrsUrl.contains(
                "/fake/",
            )
        ) {
            " (fake, sett PDFGENRS_URL for ekte ey-pdfgenrs)"
        } else {
            ""
        }}
        |Send utvidet OMS:   curl -s -X POST $baseUrl/lokal/soeknad
        |Følg søknaden:      curl -s $baseUrl/lokal/soeknad/<id>
        |Feil i dokarkiv:    curl -s -X POST '$baseUrl/lokal/feil/dokarkiv?antall=6'
        |Vedlegg:            se «Vedlegg lokalt» i README.md (kladd først, deretter POST /api/vedlegg)
        |Admin-API:          curl -s -H "Authorization: Bearer ${operatoertoken()}" $baseUrl/api/prosessering/task/status-oversikt
        |Dashboard:          i efterlatte-verktoy: VERKTOY_MODUS=proxy INNSENDT_SOEKNAD_BASE_URL=$baseUrl VERKTOY_LOKAL_OBO_TOKEN=<operatoer fra $baseUrl/lokal/tokens> npm run dev
        |
        """.trimMargin(),
    )
}