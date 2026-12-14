package no.nav.etterlatte.vedlegg

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import no.nav.etterlatte.funksjonsbrytere.FeatureToggle
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleProperties
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import soeknad.PostgresSoeknadRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Konfigurasjon for opplasting av vedlegg. Finnes bare når `VEDLEGG_BUCKET` er satt, og ellers starter appen
 * uten vedleggsmodul (prod). Unleash-togglen styrer om bruker kan laste opp.
 */
data class VedleggKonfig(
    val bucket: String,
    val clamavUrl: String,
    val unleash: FeatureToggleProperties,
    val grenser: VedleggGrenser = VedleggGrenser(),
) {
    companion object {
        fun fraEnv(env: Map<String, String>): VedleggKonfig? {
            val bucket = env["VEDLEGG_BUCKET"]?.takeIf { it.isNotBlank() } ?: return null

            fun krev(navn: String) = requireNotNull(env[navn]) { "$navn må være satt når VEDLEGG_BUCKET er satt" }
            return VedleggKonfig(
                bucket = bucket,
                clamavUrl = krev("CLAMAV_URL"),
                unleash =
                    FeatureToggleProperties(
                        applicationName = krev("NAIS_APP_NAME"),
                        host = krev("UNLEASH_SERVER_API_URL"),
                        apiKey = krev("UNLEASH_SERVER_API_TOKEN"),
                    ),
            )
        }
    }
}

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

/** Midlertidige dokumenttyper til Å14 er avklart. Flyttes til kontrakten i 6.1. */
enum class Dokumenttype {
    UTDANNING,
    ARBEIDSRETTET_TILTAK,
    ANNET,
}

enum class VedleggToggle(
    private val key: String,
) : FeatureToggle {
    /** Bruker kan laste opp vedlegg. Av betyr at opplasting avvises. Henting og sletting virker alltid. */
    UTVIDET_OMS_VEDLEGG("pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg"),
    ;

    override fun key() = key
}

/** Alt opplastingen trenger, koblet sammen. Opprettes bare når vedlegg er konfigurert. */
class VedleggKontekst(
    konfig: VedleggKonfig,
    soeknader: PostgresSoeknadRepository,
    toggles: FeatureToggleService = FeatureToggleService.initialiser(konfig.unleash),
    lager: VedleggLager = gcsLager(konfig.bucket),
    clamavHttpClient: HttpClient = clamavHttpClient(konfig.grenser.skanneTimeout),
) {
    val grenser = konfig.grenser

    val service =
        VedleggService(
            soeknader = soeknader,
            dao = VedleggDao(),
            lager = lager,
            skanner = ClamAvKlient(clamavHttpClient, konfig.clamavUrl),
            konverterer = PdfKonverterer(konfig.grenser),
            toggles = toggles,
            grenser = konfig.grenser,
        )
}

private fun gcsLager(bucket: String): VedleggLager {
    val httpClient = httpClientMedTimeout(30.seconds)
    return GcsVedleggLager(httpClient, bucket, token = MetadataserverToken(httpClient)::hent)
}

internal fun clamavHttpClient(timeout: Duration) = httpClientMedTimeout(timeout)

private fun httpClientMedTimeout(timeout: Duration) =
    HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = timeout.inWholeMilliseconds
            socketTimeoutMillis = timeout.inWholeMilliseconds
        }
    }