package no.nav.etterlatte.vedlegg

import no.nav.etterlatte.libs.utils.database.singleOrNull
import no.nav.etterlatte.libs.utils.database.toList
import soeknad.SoeknadID
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

enum class VedleggStatus {
    LAGRET,
    INNSENDT,
    SKAL_SLETTES,
}

data class Vedlegg(
    val id: UUID,
    val soeknadId: SoeknadID,
    val status: VedleggStatus,
    val dokumenttype: Dokumenttype,
    val filnavn: String,
    val stoerrelse: Int,
    val antallSider: Int,
    val sha256: String,
    val opprettet: Instant,
)

/** Hva som allerede er lastet opp til en kladd. [antallOpplastinger] teller også vedlegg som er slettet. */
data class VedleggForbruk(
    val antallLagret: Int,
    val bytesLagret: Long,
    val antallOpplastinger: Int,
)

data class VentendeSletting(
    val antall: Int,
    val eldste: Instant?,
)

/** Alle metodene bruker kallerens connection, så de kan kjøres i samme transaksjon som låsen på kladden. */
class VedleggDao {
    fun opprett(
        c: Connection,
        vedlegg: Vedlegg,
    ) {
        c
            .prepareStatement(
                """
                INSERT INTO vedlegg (id, soeknad_id, status, dokumenttype, filnavn, stoerrelse, antall_sider, sha256, opprettet)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use {
                it.setObject(1, vedlegg.id)
                it.setLong(2, vedlegg.soeknadId)
                it.setString(3, vedlegg.status.name)
                it.setString(4, vedlegg.dokumenttype.name)
                it.setString(5, vedlegg.filnavn)
                it.setInt(6, vedlegg.stoerrelse)
                it.setInt(7, vedlegg.antallSider)
                it.setString(8, vedlegg.sha256)
                it.setTimestamp(9, Timestamp.from(vedlegg.opprettet))
                it.executeUpdate()
            }
    }

    fun forbruk(
        c: Connection,
        soeknadId: SoeknadID,
    ): VedleggForbruk =
        c
            .prepareStatement(
                """
                SELECT count(*) FILTER (WHERE status = 'LAGRET')                   AS antall_lagret,
                       coalesce(sum(stoerrelse) FILTER (WHERE status = 'LAGRET'), 0) AS bytes_lagret,
                       count(*)                                                    AS antall_opplastinger
                FROM vedlegg
                WHERE soeknad_id = ?
                """.trimIndent(),
            ).use {
                it.setLong(1, soeknadId)
                it.executeQuery().singleOrNull {
                    VedleggForbruk(
                        antallLagret = getInt("antall_lagret"),
                        bytesLagret = getLong("bytes_lagret"),
                        antallOpplastinger = getInt("antall_opplastinger"),
                    )
                }!!
            }

    /** Vedlegg bruker har lastet opp og ikke fjernet, i den rekkefølgen de ble lastet opp. */
    fun hentLagrede(
        c: Connection,
        soeknadId: SoeknadID,
    ): List<Vedlegg> =
        c
            .prepareStatement("SELECT * FROM vedlegg WHERE soeknad_id = ? AND status = 'LAGRET' ORDER BY opprettet, id")
            .use {
                it.setLong(1, soeknadId)
                it.executeQuery().toList { tilVedlegg() }
            }

    /** Returnerer false hvis vedlegget ikke finnes, hører til en annen søknad eller ikke lenger er `LAGRET`. */
    fun markerForSletting(
        c: Connection,
        soeknadId: SoeknadID,
        id: UUID,
    ): Boolean =
        c
            .prepareStatement(
                """
                UPDATE vedlegg SET status = 'SKAL_SLETTES', skal_slettes = now()
                WHERE id = ? AND soeknad_id = ? AND status = 'LAGRET'
                """.trimIndent(),
            ).use {
                it.setObject(1, id)
                it.setLong(2, soeknadId)
                it.executeUpdate() == 1
            }

    /** Låser vedleggene til søknaden ved innsending. Kalles på ferdigstillingens connection, med kladden låst. */
    fun markerInnsendt(
        c: Connection,
        soeknadId: SoeknadID,
    ): Int =
        c
            .prepareStatement(
                "UPDATE vedlegg SET status = 'INNSENDT', innsendt = now() WHERE soeknad_id = ? AND status = 'LAGRET'",
            ).use {
                it.setLong(1, soeknadId)
                it.executeUpdate()
            }

    /** Markerer `LAGRET`-vedlegg på kladder som slettes. Innsendte vedlegg røres aldri. */
    fun markerKladdForSletting(
        c: Connection,
        soeknadIder: Collection<SoeknadID>,
    ): Int {
        if (soeknadIder.isEmpty()) return 0
        return c
            .prepareStatement(
                """
                UPDATE vedlegg SET status = 'SKAL_SLETTES', skal_slettes = now()
                WHERE soeknad_id = ANY (?) AND status = 'LAGRET'
                """.trimIndent(),
            ).use {
                it.setArray(1, c.createArrayOf("bigint", soeknadIder.toTypedArray()))
                it.executeUpdate()
            }
    }

    /**
     * Markerer `LAGRET`-vedlegg på søknader uten innhold. Det skjer når kladden slettes mens en opplasting pågår,
     * fordi slettingen ikke ser raden før opplastingen har committet.
     */
    fun markerForeldreloeseForSletting(c: Connection): Int =
        c
            .prepareStatement(
                """
                UPDATE vedlegg v SET status = 'SKAL_SLETTES', skal_slettes = now()
                WHERE v.status = 'LAGRET'
                AND NOT EXISTS (SELECT 1 FROM innhold i WHERE i.soeknad_id = v.soeknad_id)
                """.trimIndent(),
            ).use { it.executeUpdate() }

    /** De som har ventet lengst, først. */
    fun skalSlettes(
        c: Connection,
        antall: Int,
    ): List<UUID> =
        c
            .prepareStatement(
                "SELECT id FROM vedlegg WHERE status = 'SKAL_SLETTES' ORDER BY skal_slettes, id LIMIT ?",
            ).use {
                it.setInt(1, antall)
                it.executeQuery().toList { getObject("id", UUID::class.java) }
            }

    /** Sletter raden når objektet er borte. Returnerer false hvis raden ikke finnes eller ikke skal slettes. */
    fun slettRad(
        c: Connection,
        id: UUID,
    ): Boolean =
        c.prepareStatement("DELETE FROM vedlegg WHERE id = ? AND status = 'SKAL_SLETTES'").use {
            it.setObject(1, id)
            it.executeUpdate() == 1
        }

    fun ventendeSletting(c: Connection): VentendeSletting =
        c
            .prepareStatement("SELECT count(*), min(skal_slettes) FROM vedlegg WHERE status = 'SKAL_SLETTES'")
            .use {
                it.executeQuery().singleOrNull {
                    VentendeSletting(antall = getInt(1), eldste = getTimestamp(2)?.toInstant())
                }!!
            }

    private fun ResultSet.tilVedlegg() =
        Vedlegg(
            id = getObject("id", UUID::class.java),
            soeknadId = getLong("soeknad_id"),
            status = VedleggStatus.valueOf(getString("status")),
            dokumenttype = Dokumenttype.valueOf(getString("dokumenttype")),
            filnavn = getString("filnavn"),
            stoerrelse = getInt("stoerrelse"),
            antallSider = getInt("antall_sider"),
            sha256 = getString("sha256"),
            opprettet = getTimestamp("opprettet").toInstant(),
        )
}