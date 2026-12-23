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

/** Bruk bare vedleggets ID i objektnavnet, aldri fødselsnummer, søknads-ID eller filnavn. */
interface VedleggLager {
    suspend fun lagre(
        id: UUID,
        pdf: ByteArray,
    )

    suspend fun hent(id: UUID): ByteArray?

    /** Det er ikke en feil at objektet allerede er borte. */
    suspend fun slett(id: UUID)
}

class VedleggLagerFeil(
    melding: String,
) : RuntimeException(melding)

/** Vi bruker JSON-API-et fordi transitive avhengigheter i `google-cloud-storage` stopper `checkLicense`. */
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