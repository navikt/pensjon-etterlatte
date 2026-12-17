package soeknad

import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.beInstanceOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.UtkastPubliserer
import no.nav.etterlatte.adressebeskyttelse.AdressebeskyttelseService
import no.nav.etterlatte.libs.common.innsendtsoeknad.ForventetInntektTilNesteAar
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.FritekstSvar
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.Opplysning
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadRequest
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.libs.utils.test.InnsendtSoeknadFixtures
import no.nav.etterlatte.mapper
import no.nav.etterlatte.soeknad.SoeknadConflictException
import no.nav.etterlatte.soeknad.SoeknadService
import no.nav.etterlatte.toJson
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import kotlin.random.Random

internal class SoeknadServiceTest {
    private val mockRepository = mockk<SoeknadRepository>()
    private val mockUtkastPubliserer = mockk<UtkastPubliserer>()
    private val mockAdressebeskyttelseService =
        mockk<AdressebeskyttelseService>().apply {
            coEvery { hentGradering(any(), any()) } returns emptyMap()
        }

    private val service = SoeknadService(mockRepository, mockUtkastPubliserer, mockAdressebeskyttelseService)
    private val kilde = "barnepensjon-ui"

    @Test
    fun `Neste aars inntekt bevares ved mottak og lagring av forlenget OMS`() {
        val soeknad =
            InnsendtSoeknadFixtures.forlengetOmstillingsstoenad().copy(
                inntektNesteAar =
                    ForventetInntektTilNesteAar(
                        arbeidsinntekt = Opplysning(FritekstSvar("345000")),
                        naeringsinntekt = null,
                        afpInntekt = null,
                        inntektFraUtland = null,
                        andreInntekter = null,
                        noeSomKanPaavirkeInntekten = null,
                    ),
            )
        val request = mapper.readValue("""{"soeknader":[${soeknad.toJson()}]}""", SoeknadRequest::class.java)
        every { mockRepository.finnKladd(any(), any()) } returns null
        every { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) } returns Unit
        every { mockRepository.ferdigstillSoeknad(any()) } answers {
            val payload = mapper.readTree(firstArg<UlagretSoeknad>().payload)
            payload["inntekt"]["arbeidsinntekt"]["svar"]["innhold"].textValue() shouldBe "240000"
            payload["inntektNesteAar"]["arbeidsinntekt"]["svar"]["innhold"].textValue() shouldBe "345000"
            1
        }

        runBlocking {
            service.sendSoeknad(soeknad.innsender.foedselsnummer.svar, request, "forlenget-omstillingsstoenad-ui")
        } shouldBe true
        verify(exactly = 1) { mockRepository.ferdigstillSoeknad(any()) }
    }

    @Test
    fun `Gyldige søknader lagres OK som forventet`() {
        every { mockRepository.finnKladd(any(), any()) } returns LagretSoeknad(Random.nextLong(), "", """{}""")
        every { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) } returns Unit
        every { mockRepository.ferdigstillSoeknad(any()) } returns 1

        val request =
            SoeknadRequest(
                listOf(
                    InnsendtSoeknadFixtures.omstillingsSoeknad(),
                    InnsendtSoeknadFixtures.barnepensjon(),
                ),
            )

        val lagretOK =
            runBlocking {
                service.sendSoeknad(Foedselsnummer.of("11057523044"), request, kilde)
            }

        lagretOK shouldBe true

        // OMS er egen søknad: konfliktsjekk + utkast-sletting. BP for barnet: bare konfliktsjekk.
        verify(exactly = 2) { mockRepository.finnKladd("11057523044", any()) }
        verify(exactly = 1) { mockRepository.finnKladd("05111850870", any()) }
        verify(exactly = 2) { mockRepository.ferdigstillSoeknad(any()) }
        verify(exactly = 1) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) }
    }

    @Test
    fun `Hent kladd fungerer som forventet`() {
        val fnr = "24014021406"
        val lagretSoeknad = LagretSoeknad(1, fnr, """{}""")

        every { mockRepository.finnKladd(any(), any()) } returns lagretSoeknad

        val kladd = service.hentKladd(Foedselsnummer.of(fnr), kilde)

        kladd shouldBe lagretSoeknad

        verify(exactly = 1) { mockRepository.finnKladd(fnr, kilde) }
    }

    @Test
    fun `Lagre kladd fungerer som forventet`() {
        val fnr = "24014021406"

        every { mockRepository.finnKladd(any(), any()) } returns LagretSoeknad(Random.nextLong(), "", """{}""")
        every { mockRepository.lagreKladd(any()) } returns LagretSoeknad(1, fnr, """{}""")
        every { mockUtkastPubliserer.publiserOpprettUtkastTilMinSide(any(), any()) } returns Unit

        val soeknadJsonNode = mapper.valueToTree<JsonNode>("""{}""")
        val id = service.lagreKladd(Foedselsnummer.of(fnr), soeknadJsonNode, kilde)

        verify(exactly = 1) {
            mockRepository.lagreKladd(any())
        }

        id shouldBe 1
    }

    @Test
    fun `Send søknad for seg selv OG på vegne av andre`() {
        val gjenlevFnr = Foedselsnummer.of("24014021406")

        every { mockRepository.finnKladd(any(), any()) } returns LagretSoeknad(Random.nextLong(), "", """{}""")
        every { mockRepository.ferdigstillSoeknad(any()) } returns Random.nextLong(0, 100)
        every { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) } returns Unit

        val request =
            SoeknadRequest(
                listOf(
                    InnsendtSoeknadFixtures.omstillingsSoeknad(gjenlevFnr),
                    InnsendtSoeknadFixtures.barnepensjon(gjenlevFnr, Foedselsnummer.of("05111850870")),
                ),
            )

        val isSuccess =
            runBlocking {
                service.sendSoeknad(gjenlevFnr, request, kilde)
            }

        verify(exactly = 2) { mockRepository.finnKladd("24014021406", any()) }
        verify(exactly = 1) { mockRepository.finnKladd("05111850870", any()) }
        verify(exactly = 2) { mockRepository.ferdigstillSoeknad(any()) }
        verify(exactly = 1) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) }
        verify(exactly = 0) { mockRepository.slettOgKonverterKladd(any(), any()) }

        isSuccess shouldBe true
    }

    @Test
    fun `Send søknad på vegne av andre`() {
        val fnr = Foedselsnummer.of("24014021406")

        every { mockRepository.finnKladd("11057523044", any()) } returns LagretSoeknad(1, "11057523044", """{}""")
        every { mockRepository.finnKladd("05111850870", any()) } returns LagretSoeknad(2, "05111850870", """{}""")
        every { mockRepository.ferdigstillSoeknad(any()) } returns Random.nextLong(0, 100)
        every { mockRepository.slettOgKonverterKladd(any(), any()) } returns Random.nextLong(0, 100)
        every { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) } returns Unit

        val request =
            SoeknadRequest(
                listOf(
                    InnsendtSoeknadFixtures.barnepensjon(fnr, Foedselsnummer.of("11057523044")),
                    InnsendtSoeknadFixtures.barnepensjon(fnr, Foedselsnummer.of("05111850870")),
                ),
            )

        val isSuccess =
            runBlocking {
                service.sendSoeknad(fnr, request, kilde)
            }

        verify(exactly = 1) { mockRepository.finnKladd("11057523044", any()) }
        verify(exactly = 1) { mockRepository.finnKladd("05111850870", any()) }
        verify(exactly = 2) {
            mockRepository.ferdigstillSoeknad(
                match { it.innsender == fnr.value && it.erPaaVegneAvAndre() },
            )
        }
        verify(exactly = 1) { mockRepository.slettOgKonverterKladd(fnr.value, kilde) }
        // Bare innsenderens eget utkast slettes. Barnas eventuelle utkast skal ikke røres.
        verify(exactly = 1) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(fnr.value, any()) }
        verify(exactly = 0) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide("11057523044", any()) }
        verify(exactly = 0) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide("05111850870", any()) }

        isSuccess shouldBe true
    }

    @Test
    fun `Bruker har allerede innsendt søknad som medfører konflikt`() {
        val fnr = Foedselsnummer.of("24014021406")

        every { mockRepository.finnKladd("11057523044", any()) } returns LagretSoeknad(1, "11057523044", """{}""")
        every { mockRepository.finnKladd("05111850870", any()) } returns
            LagretSoeknad(2, "05111850870", """{}""").apply { status = Status.FERDIGSTILT }

        val request =
            SoeknadRequest(
                listOf(
                    InnsendtSoeknadFixtures.barnepensjon(fnr, Foedselsnummer.of("11057523044")),
                    InnsendtSoeknadFixtures.barnepensjon(fnr, Foedselsnummer.of("05111850870")),
                ),
            )

        try {
            runBlocking {
                service.sendSoeknad(fnr, request, kilde)
            }
            fail()
        } catch (e: Exception) {
            e should beInstanceOf<SoeknadConflictException>()
        }

        verify(exactly = 1) { mockRepository.finnKladd("11057523044", any()) }
        verify(exactly = 1) { mockRepository.finnKladd("05111850870", any()) }
        verify(exactly = 0) { mockRepository.ferdigstillSoeknad(any()) }
        verify(exactly = 0) { mockRepository.slettOgKonverterKladd(any(), any()) }
    }

    @Test
    fun `Søknad på vegne av andre skal ikke slette søkerens utkast eller røre søkerens kladd`() {
        val innsender = Foedselsnummer.of("24014021406")
        val soeker = "05111850870"

        every { mockRepository.finnKladd(innsender.value, any()) } returns null
        every { mockRepository.finnKladd(soeker, any()) } returns
            LagretSoeknad(7, soeker, """{"soekerens":"kladd"}""").apply { status = Status.LAGRETKLADD }
        every { mockRepository.ferdigstillSoeknad(any()) } returns 8
        every { mockRepository.slettOgKonverterKladd(any(), any()) } returns null

        val request =
            SoeknadRequest(
                listOf(InnsendtSoeknadFixtures.barnepensjon(innsender, Foedselsnummer.of(soeker))),
            )

        runBlocking {
            service.sendSoeknad(innsender, request, kilde)
        } shouldBe true

        verify(exactly = 1) {
            mockRepository.ferdigstillSoeknad(
                match { it.fnr == soeker && it.innsender == innsender.value && it.erPaaVegneAvAndre() },
            )
        }
        verify(exactly = 1) { mockRepository.slettOgKonverterKladd(innsender.value, kilde) }
        verify(exactly = 0) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) }
    }
}