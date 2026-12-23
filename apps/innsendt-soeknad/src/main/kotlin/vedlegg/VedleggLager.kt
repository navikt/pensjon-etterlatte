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
import tools.jackson.core.JacksonException
import java.io.IOException
import java.time.Instant
import java.util.UUID

/**
 * Bruk bare vedleggets ID i objektnavnet, aldri fødselsnummer, søknads-ID eller filnavn.
 * [VedleggLagerFeil] ved nettverksfeil betyr ikke nødvendigvis at operasjonen feilet hos GCS.
 */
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
) : VedleggLager {
    override suspend fun lagre(
        id: UUID,
        pdf: ByteArray,
    ): Unit = medNettverksfeil("Klarte ikke å lagre vedlegg i bucket") {
        val svar =
            httpClient.post("$GCS_URL/upload/storage/v1/b/$bucket/o") {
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

    override suspend fun hent(id: UUID): ByteArray? = medNettverksfeil("Klarte ikke å hente vedlegg fra bucket") {
        val svar =
            httpClient.get(objektUrl(id)) {
                parameter("alt", "media")
                bearer()
            }
        when {
            svar.status == HttpStatusCode.NotFound -> null
            svar.status.isSuccess() -> svar.bodyAsBytes()
            else -> throw feil("hente", svar)
        }
    }

    override suspend fun slett(id: UUID): Unit = medNettverksfeil("Klarte ikke å slette vedlegg fra bucket") {
        val svar = httpClient.delete(objektUrl(id)) { bearer() }
        if (!svar.status.isSuccess() && svar.status != HttpStatusCode.NotFound) throw feil("slette", svar)
    }

    private suspend fun HttpRequestBuilder.bearer() = header(HttpHeaders.Authorization, "Bearer ${token()}")

    private fun objektUrl(id: UUID) = "$GCS_URL/storage/v1/b/$bucket/o/${objektnavn(id).encodeURLParameter()}"

    private fun feil(
        handling: String,
        svar: HttpResponse,
    ) = VedleggLagerFeil("Klarte ikke å $handling vedlegg i bucket: GCS svarte ${svar.status.value}")

    companion object {
        private const val GCS_URL = "https://storage.googleapis.com"

        fun objektnavn(id: UUID) = "vedlegg/$id"
    }
}

class MetadataserverToken(
    private val httpClient: HttpClient,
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
        val innhold =
            medNettverksfeil("Klarte ikke å hente token fra metadataserveren") {
                val svar = httpClient.get(TOKEN_URL) { header("Metadata-Flavor", "Google") }
                if (!svar.status.isSuccess()) throw VedleggLagerFeil("Metadataserveren svarte ${svar.status.value}")
                svar.bodyAsText()
            }
        val json =
            try {
                mapper.readTree(innhold)
            } catch (_: JacksonException) {
                throw VedleggLagerFeil(UGYLDIG_SVAR)
            } ?: throw VedleggLagerFeil(UGYLDIG_SVAR)
        val token =
            json.path("access_token").takeIf { it.isTextual }?.asString()?.takeIf { it.isNotBlank() }
                ?: throw VedleggLagerFeil(UGYLDIG_SVAR)
        val utloeperOm =
            json.path("expires_in").takeIf { it.isIntegralNumber && it.canConvertToInt() }?.asLong()?.takeIf { it > 0 }
                ?: throw VedleggLagerFeil(UGYLDIG_SVAR)
        return token to naa().plusSeconds(utloeperOm - 60)
    }

    private companion object {
        const val TOKEN_URL = "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token"
        const val UGYLDIG_SVAR = "Metadataserveren ga et ugyldig tokensvar"
    }
}

private suspend fun <T> medNettverksfeil(
    melding: String,
    handling: suspend () -> T,
): T =
    try {
        handling()
    } catch (_: IOException) {
        throw VedleggLagerFeil("$melding: nettverksfeil")
    }