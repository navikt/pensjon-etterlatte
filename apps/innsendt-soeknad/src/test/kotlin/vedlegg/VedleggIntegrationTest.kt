package no.nav.etterlatte.vedlegg

import apiTestModule
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.ThrowableProxyUtil
import ch.qos.logback.core.read.ListAppender
import io.getunleash.UnleashContext
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import no.nav.etterlatte.UtkastPubliserer
import no.nav.etterlatte.adressebeskyttelse.AdressebeskyttelseService
import no.nav.etterlatte.funksjonsbrytere.FeatureToggle
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadRequest
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadType
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.libs.utils.test.InnsendtSoeknadFixtures
import no.nav.etterlatte.lokal.SyntetiskeFnr
import no.nav.etterlatte.mapper
import no.nav.etterlatte.mottak.KunKafkaMottak
import no.nav.etterlatte.soeknad.SoeknadService
import no.nav.etterlatte.soeknad.soknadApi
import no.nav.etterlatte.toJson
import opprettInMemoryDatabase
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.slf4j.LoggerFactory
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import soeknad.Mottaksflyt
import soeknad.PostgresSoeknadRepository
import soeknad.Status
import soeknad.UlagretSoeknad
import soeknad.addToken
import tools.jackson.databind.JsonNode
import java.util.UUID
import javax.sql.DataSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VedleggIntegrationTest {
    @Container
    private val postgreSQLContainer = PostgreSQLContainer<Nothing>("postgres:14")

    private lateinit var dataSource: DataSource
    private lateinit var db: PostgresSoeknadRepository
    private lateinit var lager: MinneVedleggLager

    private val kilde = "utvidet-omstillingsstoenad-ui"
    private val grenser =
        VedleggGrenser(maksBytesPerFil = 200_000, maksAntallPerSoeknad = 2, maksOpplastingerPerKladd = 4)
    private val toggles = Toggles()

    @Volatile private var skanning: suspend () -> Skanneresultat = { Skanneresultat.Ren }

    private val logg = ListAppender<ILoggingEvent>()

    private val service
        get() =
            VedleggService(
                soeknader = db,
                dao = VedleggDao(),
                lager = lager,
                skanner = { skanning() },
                konverterer = PdfKonverterer(grenser),
                toggles = toggles,
                grenser = grenser,
            )

    @BeforeAll
    fun beforeAll() {
        val (_, dsb) = opprettInMemoryDatabase(postgreSQLContainer)
        dataSource = dsb.dataSource
        db = PostgresSoeknadRepository.using(dataSource)
        (LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger).addAppender(logg)
        logg.start()
    }

    @BeforeEach
    fun nyttLager() {
        lager = MinneVedleggLager()
    }

    @AfterEach
    fun reset() {
        dataSource.connection.use { it.prepareStatement("TRUNCATE soeknad RESTART IDENTITY CASCADE").execute() }
        toggles.paa = true
        skanning = { Skanneresultat.Ren }
        logg.list.clear()
    }

    @AfterAll
    fun afterAll() {
        (LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger).detachAppender(logg)
        postgreSQLContainer.stop()
    }

    @Test
    fun `lagrer vedlegget som PDF på kladden og viser det i lista`() =
        medApp {
            val ola = nyKladd()

            val svar = lastOpp(ola, PdfKonvertererTest.bilde("png"), filnavn = "studieplan-ola.png")

            svar.status shouldBe HttpStatusCode.Created
            val vedlegg = svar.json()
            val id = UUID.fromString(vedlegg["id"].asString())
            vedlegg["filnavn"].asString() shouldBe "studieplan-ola.png"
            vedlegg["antallSider"].asInt() shouldBe 1

            val lagret = lager.objekter.getValue(id)
            String(lagret, 0, 5) shouldBe "%PDF-"
            sha256IDatabasen(id) shouldBe VedleggService.sha256(lagret)

            val liste = hent(ola).json()
            liste.size() shouldBe 1
            liste[0]["id"].asString() shouldBe id.toString()
            liste[0]["dokumenttype"].asString() shouldBe "UTDANNING"

            loggenInneholderIkke(ola.value, "studieplan-ola")
        }

    @Test
    fun `vedlegg på en annen brukers kladd eller en annen kilde finnes ikke`() =
        medApp {
            val ola = nyKladd()
            val kari = nyKladd()
            val olasVedlegg = lastOpp(ola).json()["id"].asString()

            client
                .delete("/api/vedlegg/$olasVedlegg") {
                    parameter("kilde", kilde)
                    addToken(kari.value)
                }.status shouldBe HttpStatusCode.NotFound
            hent(kari).json().size() shouldBe 0
            hent(ola).json().size() shouldBe 1

            hent(ola, kilde = "omstillingsstoenad-ui").status shouldBe HttpStatusCode.NotFound
            lastOpp(SyntetiskeFnr.neste()).status shouldBe HttpStatusCode.NotFound
        }

    @Test
    fun `virus, feil filtype og for stor fil avvises uten at noe lagres`() =
        medApp {
            val ola = nyKladd()

            skanning = { Skanneresultat.Virus("Eicar-Signature") }
            lastOpp(ola).feilkode() shouldBe (HttpStatusCode.BadRequest to "VIRUS")

            skanning = { Skanneresultat.Feil("ClamAV svarte 503") }
            lastOpp(ola).status shouldBe HttpStatusCode.ServiceUnavailable

            skanning = { Skanneresultat.Ren }
            lastOpp(ola, "dette er tekst".toByteArray(), filnavn = "ola.pdf").feilkode() shouldBe
                (HttpStatusCode.BadRequest to "FILTYPE")
            lastOpp(ola, ByteArray(grenser.maksBytesPerFil.toInt() + 1)).feilkode() shouldBe
                (HttpStatusCode.PayloadTooLarge to "FOR_STOR")

            antallRader() shouldBe 0
            lager.objekter.shouldBeEmpty()
            loggenInneholderIkke(ola.value, "ola.pdf", "dette er tekst")
        }

    @Test
    fun `grensene for antall vedlegg og opplastinger per kladd holder`() =
        medApp {
            val ola = nyKladd()
            val foerste = lastOpp(ola).json()["id"].asString()
            lastOpp(ola).status shouldBe HttpStatusCode.Created
            lastOpp(ola).feilkode() shouldBe (HttpStatusCode.BadRequest to "FOR_MANGE")

            slett(ola, foerste).status shouldBe HttpStatusCode.NoContent
            lastOpp(ola).status shouldBe HttpStatusCode.Created
            slett(ola, hent(ola).json()[0]["id"].asString())
            lastOpp(ola).status shouldBe HttpStatusCode.Created

            // Fire opplastinger totalt, også de som er slettet. Ingen flere, selv om det er plass i lista.
            slett(ola, hent(ola).json()[0]["id"].asString())
            hent(ola).json().size() shouldBe 1
            lastOpp(ola).feilkode() shouldBe (HttpStatusCode.BadRequest to "FOR_MANGE")
        }

    @Test
    fun `samtidige opplastinger kan ikke passere grensen`() =
        medApp {
            val ola = nyKladd()
            lastOpp(ola).status shouldBe HttpStatusCode.Created
            skanning = {
                delay(300)
                Skanneresultat.Ren
            }

            val svar = coroutineScope { (1..2).map { async { lastOpp(ola).status } }.awaitAll() }

            svar shouldContainExactlyInAnyOrder listOf(HttpStatusCode.Created, HttpStatusCode.BadRequest)
            hent(ola).json().size() shouldBe 2
            lager.objekter shouldHaveSize 2
        }

    @Test
    fun `sletting fjerner vedlegget fra lista med en gang`() =
        medApp {
            val ola = nyKladd()
            val id = lastOpp(ola).json()["id"].asString()

            slett(ola, id).status shouldBe HttpStatusCode.NoContent
            hent(ola).json().size() shouldBe 0
            slett(ola, id).status shouldBe HttpStatusCode.NotFound
            slett(ola, "ikke-en-uuid").status shouldBe HttpStatusCode.NotFound
            statusIDatabasen(UUID.fromString(id)) shouldBe "SKAL_SLETTES"
        }

    @Test
    fun `opplasting er av når togglen er av, men lista kan fortsatt hentes`() =
        medApp {
            val ola = nyKladd()
            toggles.paa = false

            lastOpp(ola).status shouldBe HttpStatusCode.NotFound
            hent(ola).status shouldBe HttpStatusCode.OK
        }

    @Test
    fun `innsendt søknad kan ikke få nye vedlegg, og innsendte vedlegg kan ikke fjernes`() =
        medApp {
            val ola = nyKladd()
            val id = lastOpp(ola).id()
            val soeknad = UlagretSoeknad(ola.value, "{}", kilde, SoeknadType.UTVIDET_OMSTILLINGSSTOENAD)

            // Tabellen er fasit: en søknad med vedlegg kan ikke havne i Kafka-løpet.
            assertThrows<IllegalStateException> { db.ferdigstillSoeknad(soeknad) }
            statusIDatabasen(id) shouldBe "LAGRET"

            db.ferdigstillSoeknadForProsessering(soeknad) { _, _ -> }

            lastOpp(ola).status shouldBe HttpStatusCode.Conflict
            slett(ola, id.toString()).status shouldBe HttpStatusCode.Conflict
            statusIDatabasen(id) shouldBe "INNSENDT"
            kolonne(id, "innsendt") shouldNotBe null
        }

    @Test
    fun `søknad med vedlegg avvises tydelig når prosesseringsløpet er av, og ingenting forkastes`() =
        medApp {
            val ola = nyKladd()
            val id = lastOpp(ola).id()

            sendInn(ola).feilkode() shouldBe (HttpStatusCode.UnprocessableEntity to "VEDLEGG_MOTTAK_AV")

            db.finnKladd(ola.value, kilde)!!.status shouldBe Status.LAGRETKLADD
            statusIDatabasen(id) shouldBe "LAGRET"
            hent(ola).json().size() shouldBe 1

            // Uten vedlegg går søknaden til Kafka-løpet som før.
            slett(ola, id.toString()).status shouldBe HttpStatusCode.NoContent
            sendInn(ola).status shouldBe HttpStatusCode.OK
            val soeknadId = db.finnKladd(ola.value, kilde)!!.id
            db.mottaksflyt(soeknadId) shouldBe Mottaksflyt.KAFKA
            loggenInneholderIkke(ola.value, "dokument.pdf")
        }

    @Test
    fun `opplasting som blir ferdig etter innsendingen, avvises og ryddes bort`() =
        medApp {
            val ola = nyKladd()
            val lagret = CompletableDeferred<Unit>()
            val slipp = CompletableDeferred<Unit>()
            lager.etterLagring = {
                lagret.complete(Unit)
                slipp.await()
            }

            coroutineScope {
                val opplasting = async { lastOpp(ola) }
                lagret.await()
                lager.etterLagring = {}

                sendInn(ola).status shouldBe HttpStatusCode.OK
                slipp.complete(Unit)

                opplasting.await().status shouldBe HttpStatusCode.Conflict
            }

            antallRader() shouldBe 0
            lager.objekter.shouldBeEmpty()
            db.mottaksflyt(db.finnKladd(ola.value, kilde)!!.id) shouldBe Mottaksflyt.KAFKA
        }

    @Test
    fun `fjernede vedlegg og slettede kladder blir SKAL_SLETTES, og jobben sletter objekt og rad`() =
        medApp {
            val ola = nyKladd()
            val kari = nyKladd()
            val per = nyKladd()
            val olasFjernede = lastOpp(ola).id()
            slett(ola, olasFjernede.toString())
            val olas = lastOpp(ola).id()
            val karis = lastOpp(kari).id()
            val pers = lastOpp(per).id()

            client
                .delete("/api/kladd") {
                    parameter("kilde", kilde)
                    addToken(ola.value)
                }.status shouldBe HttpStatusCode.OK
            db.slettOgKonverterKladd(kari.value, kilde)
            db.ferdigstillSoeknadForProsessering(
                UlagretSoeknad(per.value, "{}", kilde, SoeknadType.UTVIDET_OMSTILLINGSSTOENAD),
            ) { _, _ -> }

            listOf(olasFjernede, olas, karis).map(::statusIDatabasen) shouldBe List(3) { "SKAL_SLETTES" }
            statusIDatabasen(pers) shouldBe "INNSENDT"

            // Ett objekt er allerede borte, og bucketen feiler på et annet.
            lager.objekter.remove(olas)
            lager.slettingFeiler = setOf(karis)
            val registry = SimpleMeterRegistry()
            val jobb = VedleggOppryddingJobb(db, VedleggDao(), lager, registry)
            registry.get("etterlatte_vedlegg_skal_slettes").gauge().value() shouldBe 3.0
            val eldste = registry.get("etterlatte_vedlegg_skal_slettes_eldste_sekunder").gauge().value()
            eldste shouldBeGreaterThanOrEqual 0.0

            jobb.ryddOpp() shouldBe 2

            statusIDatabasen(karis) shouldBe "SKAL_SLETTES"
            lager.objekter.keys shouldBe setOf(karis, pers)

            lager.slettingFeiler = emptySet()
            jobb.ryddOpp() shouldBe 1
            jobb.ryddOpp() shouldBe 0

            // Innsendte vedlegg slettes ikke før mottaket er fullført.
            antallRader() shouldBe 1
            lager.objekter.keys shouldBe setOf(pers)
            jobb.ventende() shouldBe VentendeSletting(0, null)
            loggenInneholderIkke(ola.value, kari.value, per.value, "dokument.pdf")
        }

    @Test
    fun `vedlegg på en kladd som ble slettet under opplastingen, ryddes av jobben`() =
        medApp {
            val ola = nyKladd()
            val id = lastOpp(ola).id()
            dataSource.connection.use { it.prepareStatement("DELETE FROM innhold").executeUpdate() }

            VedleggOppryddingJobb(db, VedleggDao(), lager, SimpleMeterRegistry()).ryddOpp() shouldBe 1

            antallRader() shouldBe 0
            lager.objekter.containsKey(id) shouldBe false
        }

    @Test
    fun `kladd med nylig opplasting utløper ikke, men vedleggene markeres når kladden utløper`() =
        medApp {
            val ola = nyKladd()
            val kladdId = db.finnKladd(ola.value, kilde)!!.id
            val id = lastOpp(ola).id()
            oppdater("UPDATE hendelse SET opprettet = now() - interval '4 days'")

            db.slettUtgaatteKladder() shouldBe emptyList()
            statusIDatabasen(id) shouldBe "LAGRET"

            oppdater("UPDATE vedlegg SET opprettet = now() - interval '4 days'")

            db.slettUtgaatteKladder().map { it.id } shouldBe listOf(kladdId)
            statusIDatabasen(id) shouldBe "SKAL_SLETTES"
            db.finnKladd(ola.value, kilde) shouldBe null
        }

    private val soeknadService
        get() =
            SoeknadService(
                db,
                mockk<UtkastPubliserer>(relaxed = true),
                mockk<AdressebeskyttelseService>().apply { coEvery { hentGradering(any(), any()) } returns emptyMap() },
                KunKafkaMottak,
            )

    private fun medApp(test: suspend ApplicationTestBuilder.() -> Unit) =
        testApplication {
            application {
                apiTestModule {
                    vedleggApi(service, grenser)
                    soknadApi(soeknadService)
                }
            }
            test()
        }

    private suspend fun ApplicationTestBuilder.sendInn(fnr: Foedselsnummer): HttpResponse =
        client.post("/api/soeknad") {
            parameter("kilde", kilde)
            addToken(fnr.value)
            contentType(ContentType.Application.Json)
            val soeknad = InnsendtSoeknadFixtures.utvidetOmstillingsstoenad(innsenderFnr = fnr)
            setBody(SoeknadRequest(listOf(soeknad)).toJson())
        }

    private suspend fun HttpResponse.id(): UUID {
        status shouldBe HttpStatusCode.Created
        return UUID.fromString(json()["id"].asString())
    }

    private fun oppdater(sql: String) = dataSource.connection.use { it.prepareStatement(sql).executeUpdate() }

    private fun nyKladd(): Foedselsnummer =
        SyntetiskeFnr.neste().also { db.lagreKladd(UlagretSoeknad(it.value, "{}", kilde)) }

    private suspend fun ApplicationTestBuilder.lastOpp(
        fnr: Foedselsnummer,
        innhold: ByteArray = PdfKonvertererTest.pdf(sider = 1),
        filnavn: String = "dokument.pdf",
    ): HttpResponse =
        client.post("/api/vedlegg") {
            parameter("kilde", kilde)
            parameter("dokumenttype", "UTDANNING")
            addToken(fnr.value)
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            "file",
                            innhold,
                            Headers.build { append(HttpHeaders.ContentDisposition, "filename=\"$filnavn\"") },
                        )
                    },
                ),
            )
        }

    private suspend fun ApplicationTestBuilder.hent(
        fnr: Foedselsnummer,
        kilde: String = this@VedleggIntegrationTest.kilde,
    ) = client.get("/api/vedlegg") {
        parameter("kilde", kilde)
        addToken(fnr.value)
    }

    private suspend fun ApplicationTestBuilder.slett(
        fnr: Foedselsnummer,
        id: String,
    ) = client.delete("/api/vedlegg/$id") {
        parameter("kilde", kilde)
        addToken(fnr.value)
    }

    private suspend fun HttpResponse.json(): JsonNode = mapper.readTree(bodyAsText())

    private suspend fun HttpResponse.feilkode() = status to json()["kode"].asString()

    private fun antallRader() =
        dataSource.connection.use {
            it
                .prepareStatement("SELECT count(*) FROM vedlegg")
                .executeQuery()
                .apply { next() }
                .getInt(1)
        }

    private fun kolonne(
        id: UUID,
        kolonne: String,
    ): String? =
        dataSource.connection.use {
            it
                .prepareStatement("SELECT $kolonne FROM vedlegg WHERE id = ?")
                .apply { setObject(1, id) }
                .executeQuery()
                .apply { next() }
                .getString(1)
        }

    private fun sha256IDatabasen(id: UUID) = kolonne(id, "sha256")

    private fun statusIDatabasen(id: UUID) = kolonne(id, "status")

    private fun loggenInneholderIkke(vararg tekster: String) {
        val alt =
            logg.list.joinToString("\n") { e ->
                e.formattedMessage +
                    (e.throwableProxy?.let(ThrowableProxyUtil::asString) ?: "")
            }
        tekster.forEach { alt shouldNotContain it }
    }

    private class Toggles : FeatureToggleService {
        @Volatile var paa = true

        override fun isEnabled(
            toggleId: FeatureToggle,
            defaultValue: Boolean,
            context: UnleashContext?,
        ) = toggleId == VedleggToggle.UTVIDET_OMS_VEDLEGG && paa
    }
}