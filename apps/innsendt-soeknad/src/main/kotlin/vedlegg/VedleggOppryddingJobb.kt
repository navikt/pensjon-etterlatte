package no.nav.etterlatte.vedlegg

import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.internal.Metrikker
import no.nav.etterlatte.jobs.LeaderElection
import no.nav.etterlatte.shuttingDown
import org.slf4j.LoggerFactory
import soeknad.PostgresSoeknadRepository
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Timer
import kotlin.concurrent.fixedRateTimer

/**
 * Sletter vedlegg med status `SKAL_SLETTES`: først objektet i bucketen, deretter raden. Stopper jobben midt i,
 * blir raden liggende og slettes neste gang. Det er ikke en feil at objektet allerede er borte.
 *
 * Innsendte vedlegg har status `INNSENDT` og røres ikke før mottaket har markert dem for sletting (6.6).
 */
class VedleggOppryddingJobb(
    private val soeknader: PostgresSoeknadRepository,
    private val dao: VedleggDao,
    private val lager: VedleggLager,
    registry: MeterRegistry = Metrikker.registry,
    private val batchStoerrelse: Int = 100,
    private val naa: () -> Instant = Instant::now,
) {
    private val logger = LoggerFactory.getLogger(VedleggOppryddingJobb::class.java)

    init {
        Gauge
            .builder("etterlatte_vedlegg_skal_slettes") { ventende().antall }
            .description("Vedlegg som venter på sletting fra bucket og tabell")
            .register(registry)
        Gauge
            .builder("etterlatte_vedlegg_skal_slettes_eldste_sekunder") {
                ventende().eldste?.let { Duration.between(it, naa()).seconds } ?: 0
            }.description("Hvor lenge vedlegget som har ventet lengst på sletting, har ventet")
            .register(registry)
    }

    fun ventende(): VentendeSletting = soeknader.iTransaksjon { dao.ventendeSletting(it) }

    fun schedule(): Timer {
        logger.info("Setter opp ${this.javaClass.simpleName}")

        return fixedRateTimer(
            name = this.javaClass.simpleName,
            initialDelay = Duration.of(2, ChronoUnit.MINUTES).toMillis(),
            period = Duration.of(5, ChronoUnit.MINUTES).toMillis(),
        ) {
            runBlocking {
                try {
                    if (LeaderElection.isLeader() && !shuttingDown.get()) ryddOpp()
                } catch (e: Exception) {
                    // Bare klassenavnet: en databasefeil kan inneholde raden med filnavnet.
                    logger.error("Opprydding av vedlegg feilet (${e.javaClass.name})")
                }
            }
        }
    }

    /** Returnerer antall vedlegg som er slettet fra både bucket og tabell. */
    suspend fun ryddOpp(): Int {
        val foreldreloese = soeknader.iTransaksjon { dao.markerForeldreloeseForSletting(it) }
        if (foreldreloese > 0) logger.info("Markerte $foreldreloese vedlegg på slettede kladder for sletting")

        var slettet = 0
        soeknader.iTransaksjon { dao.skalSlettes(it, batchStoerrelse) }.forEach { id ->
            try {
                lager.slett(id)
                if (soeknader.iTransaksjon { dao.slettRad(it, id) }) slettet++
            } catch (e: Exception) {
                logger.warn("Klarte ikke å slette vedlegg $id. Prøver igjen neste gang (${e.javaClass.simpleName})")
            }
        }
        if (slettet > 0) logger.info("Slettet $slettet vedlegg fra bucket og tabell")
        return slettet
    }
}