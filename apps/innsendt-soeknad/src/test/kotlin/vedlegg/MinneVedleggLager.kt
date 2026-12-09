package no.nav.etterlatte.vedlegg

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Bucket i minnet for tester og lokal kjøring. */
class MinneVedleggLager : VedleggLager {
    val objekter = ConcurrentHashMap<UUID, ByteArray>()

    override suspend fun lagre(
        id: UUID,
        pdf: ByteArray,
    ) {
        check(objekter.putIfAbsent(id, pdf) == null) { "Objektet finnes allerede" }
    }

    override suspend fun hent(id: UUID): ByteArray? = objekter[id]

    override suspend fun slett(id: UUID) {
        objekter.remove(id)
    }
}