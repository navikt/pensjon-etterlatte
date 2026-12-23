package no.nav.etterlatte.vedlegg

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Midlertidige grenser til Å17 er avklart. Se vedlegg.md. */
data class VedleggGrenser(
    val maksBytesPerFil: Long = 10 * MB,
    val maksAntallPerSoeknad: Int = 10,
    val maksBytesPerSoeknad: Long = 30 * MB,
    val maksSider: Int = 50,
    val maksPiksler: Long = 40_000_000,
    val maksOpplastingerPerKladd: Int = 30,
    val samtidigeFiler: Int = 2,
    val ventPaaLedigPlass: Duration = 10.seconds,
    val skanneTimeout: Duration = 95.seconds,
) {
    companion object {
        const val MB = 1024L * 1024L
    }
}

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