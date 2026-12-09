package no.nav.etterlatte.vedlegg

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Bucket i minnet for tester og lokal kjøring. */
class MinneVedleggLager : VedleggLager {
    val objekter = ConcurrentHashMap<UUID, ByteArray>()

    /** Kjøres når objektet er lagret. Tester bruker den til å holde igjen en opplasting. */
    @Volatile var etterLagring: suspend () -> Unit = {}

    /** Objekter som ikke kan slettes, som om bucketen svarer med feil. */
    @Volatile var slettingFeiler: Set<UUID> = emptySet()

    override suspend fun lagre(
        id: UUID,
        pdf: ByteArray,
    ) {
        check(objekter.putIfAbsent(id, pdf) == null) { "Objektet finnes allerede" }
        etterLagring()
    }

    override suspend fun hent(id: UUID): ByteArray? = objekter[id]

    override suspend fun slett(id: UUID) {
        if (id in slettingFeiler) throw VedleggLagerFeil("Klarte ikke å slette vedlegg i bucket: GCS svarte 503")
        objekter.remove(id)
    }
}