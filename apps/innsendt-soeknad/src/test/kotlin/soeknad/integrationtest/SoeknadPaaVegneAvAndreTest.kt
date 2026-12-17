package soeknad.integrationtest

import SoeknadIntegrationTest
import apiTestModule
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.verify
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadRequest
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.libs.utils.test.InnsendtSoeknadFixtures
import no.nav.etterlatte.soeknad.soknadApi
import no.nav.etterlatte.toJson
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import soeknad.Kilder
import soeknad.Status
import soeknad.addToken

@DisplayName("Søknad på vegne av andre skal ikke røre søkerens egen kladd")
internal class SoeknadPaaVegneAvAndreTest : SoeknadIntegrationTest() {
    companion object {
        private const val INNSENDER = "19468741094"
        private const val SOEKER_MED_EGEN_KLADD = "21461297037"
        private const val AVDOED = "16448705149"
    }

    private val kildeBP = Kilder.BARNEPENSJON_UI

    @Test
    fun `Søkerens kladd og utkast skal være urørt etter at en annen sender inn søknad på søkeren`() {
        every { mockUtkastPubliserer.publiserOpprettUtkastTilMinSide(any(), any()) } returns Unit
        every { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) } returns Unit

        val soekerensKladd = """{"harSamtykket":"true","eier":"soeker"}"""
        val soeknadFraInnsender =
            SoeknadRequest(
                listOf(
                    InnsendtSoeknadFixtures.barnepensjon(
                        innsenderFnr = Foedselsnummer.of(INNSENDER),
                        soekerFnr = Foedselsnummer.of(SOEKER_MED_EGEN_KLADD),
                        avdoed = Foedselsnummer.of(AVDOED),
                    ),
                ),
            )

        testApplication {
            application {
                apiTestModule { soknadApi(service) }
            }

            // 1. Søkeren lagrer sin egen kladd
            client
                .post("/api/kladd") {
                    parameter("kilde", kildeBP)
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    addToken(SOEKER_MED_EGEN_KLADD)
                    setBody(soekerensKladd)
                }.status shouldBe HttpStatusCode.OK

            val kladdFoer = db.finnKladd(SOEKER_MED_EGEN_KLADD, kildeBP)!!
            kladdFoer.status shouldBe Status.LAGRETKLADD

            // 2. En annen person sender inn søknad med søkeren som søker
            client
                .post("/api/soeknad") {
                    parameter("kilde", kildeBP)
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    addToken(INNSENDER)
                    setBody(soeknadFraInnsender.toJson())
                }.status shouldBe HttpStatusCode.OK

            // 3. Søkerens kladd er den samme raden, med samme innhold og status
            val kladdEtter = db.finnKladd(SOEKER_MED_EGEN_KLADD, kildeBP)!!
            kladdEtter.id shouldBe kladdFoer.id
            kladdEtter.payload shouldBe soekerensKladd
            kladdEtter.status shouldBe Status.LAGRETKLADD

            // 4. Søkeren får fortsatt hentet kladden sin
            val hentet =
                client.get("/api/kladd") {
                    parameter("kilde", kildeBP)
                    addToken(SOEKER_MED_EGEN_KLADD)
                }
            hentet.status shouldBe HttpStatusCode.OK
            hentet.bodyAsText() shouldNotBe null

            // 5. Innsenderens søknad ligger som egen rad med innsender satt
            val rader =
                dsbHolder.dataSource.connection.use { conn ->
                    conn
                        .createStatement()
                        .executeQuery(
                            "SELECT soeknad_id, innsender, payload FROM innhold " +
                                "WHERE fnr = '$SOEKER_MED_EGEN_KLADD' ORDER BY soeknad_id",
                        ).let { rs ->
                            generateSequence {
                                if (rs.next()) Triple(rs.getLong(1), rs.getString(2), rs.getString(3)) else null
                            }.toList()
                        }
                }
            rader.size shouldBe 2
            rader.first().first shouldBe kladdFoer.id
            rader.first().second shouldBe SOEKER_MED_EGEN_KLADD
            rader.last().second shouldBe INNSENDER
            rader.last().third shouldBe soeknadFraInnsender.soeknader.single().toJson()
        }

        // 6. Ingen «slett utkast» for søkeren
        verify(exactly = 0) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(SOEKER_MED_EGEN_KLADD, any()) }
    }

    @Test
    fun `Ukjent kilde avvises med 400 før noe lagres`() {
        testApplication {
            application {
                apiTestModule { soknadApi(service) }
            }

            client
                .post("/api/kladd") {
                    parameter("kilde", "ikke-en-soknadsdialog")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    addToken(INNSENDER)
                    setBody(dummyKladd)
                }.status shouldBe HttpStatusCode.BadRequest
        }

        db.finnKladd(INNSENDER, "ikke-en-soknadsdialog") shouldBe null
    }
}