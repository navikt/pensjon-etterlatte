package no.nav.etterlatte.soeknad

import io.micrometer.core.instrument.Counter
import no.nav.etterlatte.UtkastPubliserer
import no.nav.etterlatte.adressebeskyttelse.AdressebeskyttelseService
import no.nav.etterlatte.adressebeskyttelse.finnUnikeBarn
import no.nav.etterlatte.adressebeskyttelse.fjernStedslokaliserendeInfo
import no.nav.etterlatte.internal.Metrikker.registry
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadRequest
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadType
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.mottak.KunKafkaMottak
import no.nav.etterlatte.mottak.MottakStarter
import no.nav.etterlatte.pdl.Gradering
import no.nav.etterlatte.sikkerLogg
import no.nav.etterlatte.toJson
import org.slf4j.LoggerFactory
import soeknad.LagretSoeknad
import soeknad.Mottaksflyt
import soeknad.SoeknadID
import soeknad.SoeknadRepository
import soeknad.Status
import soeknad.UlagretSoeknad
import tools.jackson.databind.JsonNode
import java.sql.Connection
import java.util.UUID

class SoeknadService(
    private val db: SoeknadRepository,
    private val publiserUtkast: UtkastPubliserer,
    private val adressebeskyttelseService: AdressebeskyttelseService,
    private val mottak: MottakStarter = KunKafkaMottak,
) {
    private val logger = LoggerFactory.getLogger(SoeknadService::class.java)

    suspend fun sendSoeknad(
        innloggetBrukerFnr: Foedselsnummer,
        request: SoeknadRequest,
        kilde: String,
    ): Boolean {
        sikkerLogg.info("Mottok ${request.soeknader.size} søknad(er) fra bruker $innloggetBrukerFnr")
        logger.info("Forsøker lagring av mottatte søknader (antall=${request.soeknader.size})")
        // Verifisere at det er innlogget bruker som er registrert som innsender

        request.soeknader.forEach {
            Counter
                .builder("etterlatte_soeknad_total")
                .description("Teller alle mottatte søknader")
                .tag("type", it.type.name)
                .register(registry)
                .increment()
        }

        val sikretRequest = vurderAdressebeskyttelse(request)

        validerInnsender(innloggetBrukerFnr, sikretRequest)

        val ider = validerOgFerdigstillSoeknader(innloggetBrukerFnr, sikretRequest, kilde)

        return if (ider.size == sikretRequest.soeknader.size) {
            logger.info("Lagret alle (${ider.size}) innsendte søknader.")

            val innsenderSoekerIkke =
                sikretRequest.soeknader.none { it.soeker.foedselsnummer?.svar == innloggetBrukerFnr }
            if (innsenderSoekerIkke) {
                db.slettOgKonverterKladd(innloggetBrukerFnr.value, kilde)?.also {
                    publiserUtkast.publiserSlettUtkastFraMinSide(innloggetBrukerFnr.value, it)
                }
            }

            true
        } else {
            logger.error("Kun ${ider.size} av ${sikretRequest.soeknader.size} ble lagret.")
            false
        }
    }

    private suspend fun vurderAdressebeskyttelse(request: SoeknadRequest): SoeknadRequest {
        val barnMedAdressebeskyttelse =
            adressebeskyttelseService
                .hentGradering(request.finnUnikeBarn(), request.hentSaktype())
                .filter { listOf(Gradering.STRENGT_FORTROLIG, Gradering.STRENGT_FORTROLIG_UTLAND).contains(it.value) }
                .map { it.key }

        Counter
            .builder("etterlatte_soeknad_gradert_total")
            .description("Teller mottatte søknader som inneholder gradert person")
            .register(registry)
            .increment(barnMedAdressebeskyttelse.size.toDouble())

        return if (barnMedAdressebeskyttelse.isNotEmpty()) {
            logger.info("Fjerner informasjon om utenlandsadresse før søknaden(e) sendes til lagring.")
            request.fjernStedslokaliserendeInfo(barnMedAdressebeskyttelse)
        } else {
            request
        }
    }

    private fun validerInnsender(
        innloggetBrukerFnr: Foedselsnummer,
        request: SoeknadRequest,
    ) {
        val innsenderErInnlogget = request.soeknader.all { innloggetBrukerFnr == it.innsender.foedselsnummer.svar }

        if (!innsenderErInnlogget) {
            val innsenderListe = request.soeknader.map { it.innsender.foedselsnummer.svar.value }

            logger.error("Søknad innsender er ikke samme som innlogget bruker!")
            sikkerLogg.error(
                "Innsender er ikke samme som innlogget bruker ($innloggetBrukerFnr): \n" +
                    "${request.soeknader.size} søknad(er) med innsendere: $innsenderListe \n",
            )
            throw RuntimeException("Ugyldig innsender")
        }
    }

    private fun validerOgFerdigstillSoeknader(
        innloggetBrukerFnr: Foedselsnummer,
        request: SoeknadRequest,
        kilde: String,
    ): List<SoeknadID> {
        val soeknader =
            request.soeknader
                .map {
                    val fnr =
                        it.soeker.foedselsnummer
                            ?.svar
                            ?.value ?: UUID.randomUUID().toString()
                    UlagretSoeknad(fnr, it.toJson(), kilde, it.type)
                }

        val finnesKonflikter =
            soeknader
                .mapNotNull { db.finnKladd(it.fnr, it.kilde)?.status }
                .any { it != Status.LAGRETKLADD }

        if (finnesKonflikter) throw SoeknadConflictException()

        kontrollerVedleggFoerInnsending(innloggetBrukerFnr, soeknader, kilde)

        soeknader.forEach {
            db.finnKladd(it.fnr, it.kilde)?.also { soeknad ->
                publiserUtkast.publiserSlettUtkastFraMinSide(soeknad.fnr, soeknad.id)
            }
        }

        return soeknader.map {
            val ferdigstiltID =
                db.ferdigstillSoeknad(it) { c, id, antallVedlegg -> velgMottak(c, id, it.type, antallVedlegg) }
            ferdigstiltID.also { id ->
                logger.info("Ferdigstilt søknad $id (type=${it.type})")
            }
        }
    }

    /**
     * Kjøres på ferdigstillingens connection, med kladden låst. Tabellen er fasit: alle vedlegg på kladden blir med,
     * og da må søknaden til prosesseringsløpet. Vedlegg forkastes aldri uten at bruker får beskjed.
     */
    private fun velgMottak(
        c: Connection,
        id: SoeknadID,
        type: SoeknadType?,
        antallVedlegg: Int,
    ): Mottaksflyt {
        if (antallVedlegg > 0) kontrollerAtVedleggKanTasImot(type, antallVedlegg)
        return if (antallVedlegg > 0 || mottak.skalBrukeProsessering(type)) {
            mottak.start(c, id, type!!)
            Mottaksflyt.PROSESSERING
        } else {
            Mottaksflyt.KAFKA
        }
    }

    /**
     * Avviser før noe lagres. Vedleggene ligger på innsenderens kladd, som bare blir søknaden når innsender selv er
     * søker. Ellers konverteres kladden, og vedleggene ville blitt slettet.
     */
    private fun kontrollerVedleggFoerInnsending(
        innlogget: Foedselsnummer,
        soeknader: List<UlagretSoeknad>,
        kilde: String,
    ) {
        val antall = db.antallVedleggPaaKladd(innlogget.value, kilde)
        if (antall == 0) return
        val egen = soeknader.singleOrNull()?.takeIf { it.fnr == innlogget.value }
        if (egen == null) avvis(VedleggKanIkkeSendesInn.Kode.VEDLEGG_IKKE_STOETTET, antall)
        kontrollerAtVedleggKanTasImot(egen.type, antall)
    }

    private fun kontrollerAtVedleggKanTasImot(
        type: SoeknadType?,
        antall: Int,
    ) {
        if (type != SoeknadType.UTVIDET_OMSTILLINGSSTOENAD) {
            avvis(VedleggKanIkkeSendesInn.Kode.VEDLEGG_IKKE_STOETTET, antall)
        }
        if (!mottak.kanTaImotVedlegg) avvis(VedleggKanIkkeSendesInn.Kode.VEDLEGG_MOTTAK_AV, antall)
    }

    private fun avvis(
        kode: VedleggKanIkkeSendesInn.Kode,
        antall: Int,
    ): Nothing {
        logger.warn("Avviser innsending av søknad med $antall vedlegg ($kode)")
        throw VedleggKanIkkeSendesInn(kode)
    }

    fun hentKladd(
        innloggetBruker: Foedselsnummer,
        kilde: String,
    ): LagretSoeknad? {
        logger.info("Henter kladd for innlogget bruker.")
        return db.finnKladd(innloggetBruker.value, kilde)?.also {
            logger.info("Fant kladd (id=${it.id})")
        }
    }

    fun lagreKladd(
        innloggetBruker: Foedselsnummer,
        soeknad: JsonNode,
        kilde: String,
    ): SoeknadID {
        val harKladd = db.finnKladd(innloggetBruker.value, kilde)

        val lagretkladd =
            db
                .lagreKladd(UlagretSoeknad(innloggetBruker.value, soeknad.toJson(), kilde))
                .also {
                    logger.info("Lagret kladd (id=${it.id})")
                    if (harKladd == null) publiserUtkast.publiserOpprettUtkastTilMinSide(it, kilde)
                }

        return lagretkladd.id
    }

    fun slettKladd(
        innloggetBruker: Foedselsnummer,
        kilde: String,
    ) {
        logger.info("Sletter kladd for innlogget bruker.")
        db
            .slettKladd(innloggetBruker.value, kilde)
            ?.also {
                logger.info("Slettet kladd (id=$it)")
                publiserUtkast.publiserSlettUtkastFraMinSide(innloggetBruker.value, it)
            }
    }
}

internal fun SoeknadRequest.hentSaktype() = this.soeknader.first().type

class SoeknadConflictException : RuntimeException("Bruker")

/** Søknaden har vedlegg som ikke kan tas imot. Ingenting er lagret, og kladden med vedleggene står urørt. */
class VedleggKanIkkeSendesInn(
    val kode: Kode,
) : RuntimeException("Søknaden har vedlegg som ikke kan tas imot ($kode)") {
    enum class Kode {
        /** Bare utvidet omstillingsstønad, sendt inn av søker selv, kan ha vedlegg inntil videre. */
        VEDLEGG_IKKE_STOETTET,

        /** Prosesseringsløpet er ikke aktivert, og Kafka-løpet kan ikke ta imot vedlegg. */
        VEDLEGG_MOTTAK_AV,
    }
}