package soeknad

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.beInstanceOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.SoeknadPubliserer
import no.nav.etterlatte.UtkastPubliserer
import no.nav.etterlatte.adressebeskyttelse.AdressebeskyttelseService
import no.nav.etterlatte.adressebeskyttelse.fjernStedslokaliserendeInfo
import no.nav.etterlatte.libs.common.innsendtsoeknad.ForventetInntektTilNesteAar
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.FritekstSvar
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.Opplysning
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadRequest
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.libs.utils.test.InnsendtSoeknadFixtures
import no.nav.etterlatte.mapper
import no.nav.etterlatte.pdl.Gradering
import no.nav.etterlatte.soeknad.SoeknadConflictException
import no.nav.etterlatte.soeknad.SoeknadService
import no.nav.etterlatte.toJson
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.JsonNode
import kotlin.random.Random

internal class SoeknadServiceTest {
    private val mockRepository = mockk<SoeknadRepository>()
    private val mockUtkastPubliserer = mockk<UtkastPubliserer>()
    private val mockAdressebeskyttelseService =
        mockk<AdressebeskyttelseService>().apply {
            coEvery { hentGradering(any(), any()) } returns emptyMap()
        }

    private val mockSoeknadPubliserer =
        mockk<SoeknadPubliserer>().apply {
            every { publiser(any()) } returns Unit
        }
    private val service =
        SoeknadService(mockRepository, mockUtkastPubliserer, mockAdressebeskyttelseService, mockSoeknadPubliserer)
    private val kilde = "barnepensjon-ui"

    @Test
    fun `Publiserer alle søknadene etter at de er lagret`() {
        val request =
            SoeknadRequest(
                listOf(
                    InnsendtSoeknadFixtures.omstillingsSoeknad(),
                    InnsendtSoeknadFixtures.barnepensjon(),
                ),
            )
        val lagredeSoeknader = mutableListOf<LagretSoeknad>()
        val publiserteSoeknader = mutableListOf<LagretSoeknad>()
        every { mockRepository.finnKladd(any(), any()) } returns null
        every { mockRepository.ferdigstillSoeknad(any()) } answers {
            val soeknad = firstArg<UlagretSoeknad>()
            val id = lagredeSoeknader.size.toLong() + 1
            lagredeSoeknader.add(LagretSoeknad(id, soeknad.fnr, soeknad.payload))
            id
        }
        every { mockSoeknadPubliserer.publiser(capture(publiserteSoeknader)) } answers {
            lagredeSoeknader.size shouldBe request.soeknader.size
        }

        runBlocking {
            service.sendSoeknad(
                request.soeknader
                    .first()
                    .innsender.foedselsnummer.svar,
                request,
                kilde,
            )
        } shouldBe true

        publiserteSoeknader shouldContainExactly lagredeSoeknader
        verifyOrder {
            mockRepository.ferdigstillSoeknad(any())
            mockRepository.ferdigstillSoeknad(any())
            mockSoeknadPubliserer.publiser(lagredeSoeknader[0])
            mockSoeknadPubliserer.publiser(lagredeSoeknader[1])
        }
        verify(exactly = 0) {
            mockRepository.usendteSoeknader()
            mockRepository.arkiverteUtenBehandlingIDoffen()
        }
    }

    @Test
    fun `Publiserer samme adressebeskyttede innhold som lagres`() {
        val soeknad = InnsendtSoeknadFixtures.barnepensjon()
        val request = SoeknadRequest(listOf(soeknad))
        val barnFnr = requireNotNull(soeknad.soeker.foedselsnummer).svar
        soeknad.utbetalingsInformasjon shouldNotBe null
        coEvery { mockAdressebeskyttelseService.hentGradering(any(), any()) } returns
            mapOf(barnFnr to Gradering.STRENGT_FORTROLIG)
        every { mockRepository.finnKladd(any(), any()) } returns null
        every { mockRepository.slettOgKonverterKladd(any(), any()) } returns null
        val lagret = mutableListOf<UlagretSoeknad>()
        every { mockRepository.ferdigstillSoeknad(capture(lagret)) } returns 42L

        runBlocking {
            service.sendSoeknad(soeknad.innsender.foedselsnummer.svar, request, kilde)
        } shouldBe true

        val forventetPayload =
            request
                .fjernStedslokaliserendeInfo(listOf(barnFnr))
                .soeknader
                .single()
                .toJson()
        forventetPayload shouldNotBe soeknad.toJson()
        lagret.single().payload shouldBe forventetPayload
        verify(exactly = 1) {
            mockSoeknadPubliserer.publiser(LagretSoeknad(42L, barnFnr.value, forventetPayload))
        }
    }

    @Test
    fun `En publiseringsfeil stopper verken innsendingen eller publisering av de andre søknadene`() {
        val omstillingssoeknad = InnsendtSoeknadFixtures.omstillingsSoeknad()
        val barnepensjon = InnsendtSoeknadFixtures.barnepensjon()
        every { mockRepository.finnKladd(any(), any()) } returns null
        every { mockRepository.ferdigstillSoeknad(any()) } returnsMany listOf(42L, 43L)
        every { mockSoeknadPubliserer.publiser(match { it.id == 42L }) } throws
            IllegalStateException("Kunne ikke publisere søknaden")

        runBlocking {
            service.sendSoeknad(
                omstillingssoeknad.innsender.foedselsnummer.svar,
                SoeknadRequest(listOf(omstillingssoeknad, barnepensjon)),
                kilde,
            )
        } shouldBe true

        verifyOrder {
            mockRepository.ferdigstillSoeknad(any())
            mockRepository.ferdigstillSoeknad(any())
            mockSoeknadPubliserer.publiser(match { it.id == 42L })
            mockSoeknadPubliserer.publiser(match { it.id == 43L })
        }
    }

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

        verify(exactly = 2) {
            mockRepository.finnKladd("11057523044", any())
            mockRepository.ferdigstillSoeknad(any())
            mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any())
        }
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
        verify(exactly = 0) { mockSoeknadPubliserer.publiser(any()) }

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

        verify(exactly = 2) {
            mockRepository.finnKladd("24014021406", any())
            mockRepository.finnKladd("05111850870", any())
            mockRepository.ferdigstillSoeknad(any())
            mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any())
        }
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

        verify(exactly = 2) { mockRepository.finnKladd("11057523044", any()) }
        verify(exactly = 2) { mockRepository.finnKladd("05111850870", any()) }
        verify(exactly = 2) {
            mockRepository.ferdigstillSoeknad(any())
        }
        verify(exactly = 1) { mockRepository.slettOgKonverterKladd(fnr.value, kilde) }
        verify(exactly = 3) { mockUtkastPubliserer.publiserSlettUtkastFraMinSide(any(), any()) }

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
        verify(exactly = 0) { mockSoeknadPubliserer.publiser(any()) }
    }
}