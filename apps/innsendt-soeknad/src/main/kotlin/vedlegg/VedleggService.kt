package no.nav.etterlatte.vedlegg

import io.micrometer.core.instrument.Counter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.internal.Metrikker
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import org.slf4j.LoggerFactory
import soeknad.LagretSoeknad
import soeknad.PostgresSoeknadRepository
import soeknad.Status
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** Koden bruker får tilbake når et vedlegg avvises. Alle gir 400. */
enum class Avvisning {
    FILTYPE,
    FOR_STOR,
    FOR_MANGE,
    FOR_MANGE_SIDER,
    KRYPTERT_PDF,
    UGYLDIG_FIL,
    VIRUS,
}

/** Meldingene inneholder aldri fnr, filnavn eller filinnhold. */
class VedleggAvvist(
    val avvisning: Avvisning,
) : RuntimeException("Vedlegget ble avvist ($avvisning)")

class FantIkkeKladd : RuntimeException("Fant ingen kladd for bruker og kilde")

class KladdErSendtInn : RuntimeException("Kladden er allerede sendt inn")

class FantIkkeVedlegg : RuntimeException("Fant ikke vedlegget på kladden")

class OpplastingErAv : RuntimeException("Opplasting av vedlegg er slått av")

/** Fila kunne ikke kontrolleres nå. Bruker kan prøve igjen. */
class VedleggMidlertidigUtilgjengelig(
    aarsak: String,
) : RuntimeException(aarsak)

data class VedleggDto(
    val id: UUID,
    val filnavn: String,
    val dokumenttype: Dokumenttype,
    val stoerrelse: Int,
    val antallSider: Int,
)

class VedleggService(
    private val soeknader: PostgresSoeknadRepository,
    private val dao: VedleggDao,
    private val lager: VedleggLager,
    private val skanner: Virusskanner,
    private val konverterer: PdfKonverterer,
    private val toggles: FeatureToggleService,
    private val grenser: VedleggGrenser,
) {
    private val logger = LoggerFactory.getLogger(VedleggService::class.java)
    private val samtidige = Semaphore(grenser.samtidigeFiler)

    /**
     * Kontrollerer, skanner og konverterer fila, og knytter den til brukerens kladd for [kilde].
     * Objektet lagres før raden. Feiler raden, slettes objektet, og ellers tar livssyklusregelen i bucketen det.
     */
    suspend fun lastOpp(
        fnr: Foedselsnummer,
        kilde: String,
        dokumenttype: Dokumenttype,
        filnavn: String?,
        innhold: ByteArray,
    ): VedleggDto =
        try {
            if (!toggles.isEnabled(VedleggToggle.UTVIDET_OMS_VEDLEGG, defaultValue = false)) throw OpplastingErAv()
            if (innhold.isEmpty()) throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
            if (innhold.size > grenser.maksBytesPerFil) throw VedleggAvvist(Avvisning.FOR_STOR)

            val kladd = finnAapenKladd(fnr, kilde)
            soeknader.iTransaksjon { c -> kontrollerForbruk(dao.forbruk(c, kladd.id), nyeBytes = 0) }

            val filtype = Filtype.fraInnhold(innhold) ?: throw VedleggAvvist(Avvisning.FILTYPE)
            val konvertert = medLedigPlass { skannOgKonverter(innhold, filtype) }
            if (konvertert.pdf.size > grenser.maksBytesPerFil) throw VedleggAvvist(Avvisning.FOR_STOR)

            val vedlegg =
                Vedlegg(
                    id = UUID.randomUUID(),
                    soeknadId = kladd.id,
                    status = VedleggStatus.LAGRET,
                    dokumenttype = dokumenttype,
                    filnavn = rensFilnavn(filnavn),
                    stoerrelse = konvertert.pdf.size,
                    antallSider = konvertert.antallSider,
                    sha256 = sha256(konvertert.pdf),
                    opprettet = Instant.now(),
                )
            lagre(fnr, kilde, vedlegg, konvertert.pdf)

            logger.info(
                "Vedlegg ${vedlegg.id} lagret på søknad ${kladd.id} " +
                    "(filtype=$filtype, stoerrelse=${vedlegg.stoerrelse}, sider=${vedlegg.antallSider})",
            )
            tell("ok")
            vedlegg.tilDto()
        } catch (e: VedleggAvvist) {
            logger.info("Vedlegg avvist: ${e.avvisning}")
            tell(e.avvisning.name.lowercase())
            throw e
        } catch (e: VedleggMidlertidigUtilgjengelig) {
            logger.warn("Vedlegg kunne ikke kontrolleres: ${e.message}")
            tell("utilgjengelig")
            throw e
        }

    fun hentVedlegg(
        fnr: Foedselsnummer,
        kilde: String,
    ): List<VedleggDto> {
        val kladd = finnAapenKladd(fnr, kilde)
        return soeknader.iTransaksjon { c -> dao.hentLagrede(c, kladd.id) }.map { it.tilDto() }
    }

    /**
     * Fjerner vedlegget fra kladden med en gang. Objekt og rad slettes senere av [VedleggOppryddingJobb].
     * Tar samme lås som innsendingen, så et vedlegg kan ikke fjernes mens søknaden sendes inn.
     */
    fun slettVedlegg(
        fnr: Foedselsnummer,
        kilde: String,
        id: UUID,
    ) {
        val soeknadId =
            soeknader.iTransaksjon { c ->
                val kladd = soeknader.finnKladd(c, fnr.value, kilde, forOppdatering = true) ?: throw FantIkkeKladd()
                if (kladd.status != Status.LAGRETKLADD) throw KladdErSendtInn()
                if (!dao.markerForSletting(c, kladd.id, id)) throw FantIkkeVedlegg()
                kladd.id
            }
        logger.info("Vedlegg $id på søknad $soeknadId er markert for sletting")
    }

    private suspend fun skannOgKonverter(
        innhold: ByteArray,
        filtype: Filtype,
    ): KonvertertFil {
        when (val resultat = skanner.skann(innhold)) {
            Skanneresultat.Ren -> {
                Unit
            }

            is Skanneresultat.Virus -> {
                logger.warn("Virusskanning fant ${resultat.navn}")
                throw VedleggAvvist(Avvisning.VIRUS)
            }

            is Skanneresultat.Feil -> {
                throw VedleggMidlertidigUtilgjengelig(resultat.aarsak)
            }
        }
        return withContext(Dispatchers.IO) { konverterer.konverter(innhold, filtype) }
    }

    private suspend fun lagre(
        fnr: Foedselsnummer,
        kilde: String,
        vedlegg: Vedlegg,
        pdf: ByteArray,
    ) {
        lager.lagre(vedlegg.id, pdf)
        try {
            soeknader.iTransaksjon { c ->
                // Samme lås som ferdigstillingen, så grensene holder ved samtidige opplastinger og innsending.
                val laast = soeknader.finnKladd(c, fnr.value, kilde, forOppdatering = true)
                if (laast?.id != vedlegg.soeknadId || laast.status != Status.LAGRETKLADD) throw KladdErSendtInn()
                kontrollerForbruk(dao.forbruk(c, vedlegg.soeknadId), nyeBytes = vedlegg.stoerrelse.toLong())
                dao.opprett(c, vedlegg)
            }
        } catch (e: Exception) {
            runCatching { lager.slett(vedlegg.id) }
                .onFailure {
                    logger.warn(
                        "Klarte ikke å slette objekt for vedlegg ${vedlegg.id} (${it.javaClass.simpleName})",
                    )
                }
            throw e
        }
    }

    private fun kontrollerForbruk(
        forbruk: VedleggForbruk,
        nyeBytes: Long,
    ) {
        if (forbruk.antallLagret >= grenser.maksAntallPerSoeknad) throw VedleggAvvist(Avvisning.FOR_MANGE)
        if (forbruk.antallOpplastinger >= grenser.maksOpplastingerPerKladd) throw VedleggAvvist(Avvisning.FOR_MANGE)
        if (forbruk.bytesLagret + nyeBytes > grenser.maksBytesPerSoeknad) throw VedleggAvvist(Avvisning.FOR_STOR)
    }

    private fun finnAapenKladd(
        fnr: Foedselsnummer,
        kilde: String,
    ): LagretSoeknad {
        val kladd = soeknader.finnKladd(fnr.value, kilde) ?: throw FantIkkeKladd()
        if (kladd.status != Status.LAGRETKLADD) throw KladdErSendtInn()
        return kladd
    }

    private suspend fun <T> medLedigPlass(block: suspend () -> T): T {
        withTimeoutOrNull(grenser.ventPaaLedigPlass) { samtidige.acquire() }
            ?: throw VedleggMidlertidigUtilgjengelig("Ingen ledig plass til å behandle fila")
        return try {
            block()
        } finally {
            samtidige.release()
        }
    }

    private fun tell(resultat: String) =
        Counter
            .builder("etterlatte_vedlegg_opplasting_total")
            .description("Opplastinger av vedlegg etter resultat")
            .tag("resultat", resultat)
            .register(Metrikker.registry)
            .increment()

    private fun Vedlegg.tilDto() = VedleggDto(id, filnavn, dokumenttype, stoerrelse, antallSider)

    companion object {
        private const val MAKS_FILNAVN = 100

        /** Bare til visning for bruker. Fjerner sti og kontrolltegn, og avkorter. */
        internal fun rensFilnavn(original: String?): String =
            original
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.filterNot { it.isISOControl() }
                ?.trim()
                ?.take(MAKS_FILNAVN)
                ?.ifBlank { null }
                ?: "dokument"

        internal fun sha256(innhold: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(innhold).joinToString("") { "%02x".format(it) }
    }
}