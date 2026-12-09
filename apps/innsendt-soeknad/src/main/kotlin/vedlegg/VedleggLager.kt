package no.nav.etterlatte.vedlegg

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no.nav.etterlatte.mapper
import java.time.Instant
import java.util.UUID

/** Lagrer vedleggsfiler. Objektnavnet inneholder bare vedleggets id, aldri fnr, søknads-id eller filnavn. */
interface VedleggLager {
    suspend fun lagre(
        id: UUID,
        pdf: ByteArray,
    )

    suspend fun hent(id: UUID): ByteArray?

    /** Kan gjentas. Det er ikke en feil at objektet allerede er borte. */
    suspend fun slett(id: UUID)
}

/** Meldingen inneholder bare statuskoden, aldri svaret fra GCS. */
class VedleggLagerFeil(
    melding: String,
) : RuntimeException(melding)

/**
 * Lagring i GCS via JSON-API-et. Vi bruker ikke google-cloud-storage, fordi den drar inn mange transitive
 * avhengigheter som stopper `checkLicense`. Appen får tilgang til bucketen via workload identity i Nais.
 */
class GcsVedleggLager(
    private val httpClient: HttpClient,
    private val bucket: String,
    private val token: suspend () -> String,
    private val baseUrl: String = "https://storage.googleapis.com",
) : VedleggLager {
    override suspend fun lagre(
        id: UUID,
        pdf: ByteArray,
    ) {
        val svar =
            httpClient.post("$baseUrl/upload/storage/v1/b/$bucket/o") {
                parameter("uploadType", "media")
                parameter("name", objektnavn(id))
                // Skriver aldri over et objekt som finnes.
                parameter("ifGenerationMatch", 0)
                bearer()
                contentType(ContentType.Application.Pdf)
                setBody(pdf)
            }
        if (!svar.status.isSuccess()) throw feil("lagre", svar)
    }

    override suspend fun hent(id: UUID): ByteArray? {
        val svar =
            httpClient.get(objektUrl(id)) {
                parameter("alt", "media")
                bearer()
            }
        return when {
            svar.status == HttpStatusCode.NotFound -> null
            svar.status.isSuccess() -> svar.bodyAsBytes()
            else -> throw feil("hente", svar)
        }
    }

    override suspend fun slett(id: UUID) {
        val svar = httpClient.delete(objektUrl(id)) { bearer() }
        if (!svar.status.isSuccess() && svar.status != HttpStatusCode.NotFound) throw feil("slette", svar)
    }

    private suspend fun HttpRequestBuilder.bearer() = header(HttpHeaders.Authorization, "Bearer ${token()}")

    private fun objektUrl(id: UUID) = "$baseUrl/storage/v1/b/$bucket/o/${objektnavn(id).encodeURLParameter()}"

    private fun feil(
        handling: String,
        svar: HttpResponse,
    ) = VedleggLagerFeil("Klarte ikke å $handling vedlegg i bucket: GCS svarte ${svar.status.value}")

    companion object {
        fun objektnavn(id: UUID) = "vedlegg/$id"
    }
}

/** Access token for podens tjenestekonto fra GKE-metadataserveren. Caches til litt før det utløper. */
class MetadataserverToken(
    private val httpClient: HttpClient,
    private val url: String =
        "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token",
    private val naa: () -> Instant = Instant::now,
) {
    private val laas = Mutex()
    private var gjeldende: Pair<String, Instant>? = null

    suspend fun hent(): String =
        laas.withLock {
            gjeldende?.takeIf { (_, utloeper) -> naa().isBefore(utloeper) }?.first
                ?: hentNytt().also { gjeldende = it }.first
        }

    private suspend fun hentNytt(): Pair<String, Instant> {
        val svar = httpClient.get(url) { header("Metadata-Flavor", "Google") }
        if (!svar.status.isSuccess()) throw VedleggLagerFeil("Metadataserveren svarte ${svar.status.value}")
        val json = mapper.readTree(svar.bodyAsText())
        val utloeperOm = json.path("expires_in").asLong(0)
        return json.path("access_token").asString() to naa().plusSeconds(utloeperOm - 60)
    }
}