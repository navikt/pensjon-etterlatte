package no.nav.etterlatte.vedlegg

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

internal class GcsVedleggLagerTest {
    private val id = UUID.fromString("2f0c1c43-5a8f-4f7e-9a59-0b4c4d5a2b11")
    private val kall = CopyOnWriteArrayList<HttpRequestData>()

    private fun lager(svar: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        GcsVedleggLager(
            HttpClient(
                MockEngine { request ->
                    kall += request
                    svar(request)
                },
            ),
            bucket = "vedlegg-dev",
            token = { "token-123" },
        )

    @Test
    fun `lagrer med objektnavn uten personopplysninger og uten å skrive over`() =
        runBlocking<Unit> {
            lager { respond("{}") }.lagre(id, "%PDF-".toByteArray())

            val request = kall.single()
            request.method shouldBe HttpMethod.Post
            request.url.encodedPath shouldBe "/upload/storage/v1/b/vedlegg-dev/o"
            request.url.parameters["name"] shouldBe "vedlegg/$id"
            request.url.parameters["ifGenerationMatch"] shouldBe "0"
            request.url.parameters["uploadType"] shouldBe "media"
            request.headers[HttpHeaders.Authorization] shouldBe "Bearer token-123"
            String(request.body.toByteArray()) shouldBe "%PDF-"
        }

    @Test
    fun `henter og sletter med kodet objektnavn, og manglende objekt er ikke en feil`() =
        runBlocking<Unit> {
            val lager =
                lager {
                    if (it.method ==
                        HttpMethod.Get
                    ) {
                        respond("innhold")
                    } else {
                        respond("", HttpStatusCode.NotFound)
                    }
                }

            lager.hent(id)?.let(::String) shouldBe "innhold"
            lager.slett(id)

            kall[0].url.encodedPath shouldBe "/storage/v1/b/vedlegg-dev/o/vedlegg%2F$id"
            kall[0].url.parameters["alt"] shouldBe "media"
            kall[1].method shouldBe HttpMethod.Delete
            lager { respond("", HttpStatusCode.NotFound) }.hent(id) shouldBe null
        }

    @Test
    fun `feil fra GCS gir unntak uten innholdet i svaret`() {
        val lager = lager { respond("hemmelig detalj", HttpStatusCode.Forbidden) }

        val feil = assertThrows<VedleggLagerFeil> { runBlocking { lager.lagre(id, byteArrayOf(1)) } }

        feil.message!! shouldNotContain "hemmelig"
        feil.message!! shouldBe "Klarte ikke å lagre vedlegg i bucket: GCS svarte 403"
    }

    @Test
    fun `nettverksfeil gir lagerfeil for alle operasjoner uten nytt forsøk`() {
        val lager = lager { throw IOException("hemmelig detalj") }
        val operasjoner: List<suspend () -> Unit> =
            listOf(
                { lager.lagre(id, byteArrayOf(1)) },
                { lager.hent(id) },
                { lager.slett(id) },
            )

        operasjoner.forEach { operasjon ->
            val feil = assertThrows<VedleggLagerFeil> { runBlocking { operasjon() } }
            feil.message!! shouldNotContain "hemmelig"
            feil.cause shouldBe null
        }
        kall.map { it.method } shouldBe listOf(HttpMethod.Post, HttpMethod.Get, HttpMethod.Delete)
    }

    @Test
    fun `kansellering blir ikke oversatt til lagerfeil`() {
        val lager = lager { throw CancellationException("Avbrutt") }

        assertThrows<CancellationException> { runBlocking { lager.slett(id) } }
    }

    @Test
    fun `timeout ved tokenhenting gir lagerfeil`() {
        val token =
            MetadataserverToken(
                HttpClient(MockEngine { throw HttpRequestTimeoutException(it) }),
            )

        val feil = assertThrows<VedleggLagerFeil> { runBlocking { token.hent() } }
        feil.message shouldBe "Klarte ikke å hente token fra metadataserveren: nettverksfeil"
    }

    @Test
    fun `ugyldige tokensvar gir lagerfeil og caches ikke`() {
        val svar =
            listOf(
                """{"access_token":"test-verdi","expires_in":""",
                """{"expires_in":3600}""",
                """{"access_token":" ","expires_in":3600}""",
                """{"access_token":42,"expires_in":3600}""",
                """{"access_token":"test-verdi"}""",
                """{"access_token":"test-verdi","expires_in":0}""",
                """{"access_token":"test-verdi","expires_in":"3600"}""",
            )

        var antallKall = 0
        val token =
            MetadataserverToken(
                HttpClient(MockEngine { respond(svar[antallKall++]) }),
            )

        repeat(svar.size) {
            val feil = assertThrows<VedleggLagerFeil> { runBlocking { token.hent() } }
            feil.message shouldBe "Metadataserveren ga et ugyldig tokensvar"
            feil.cause shouldBe null
        }
        antallKall shouldBe svar.size
    }

    @Test
    fun `token fra metadataserveren caches til litt før det utløper`() =
        runBlocking<Unit> {
            var naa = Instant.parse("2026-12-09T10:00:00Z")
            var nummer = 0
            val token =
                MetadataserverToken(
                    HttpClient(
                        MockEngine { request ->
                            request.headers["Metadata-Flavor"] shouldBe "Google"
                            respond("""{"access_token":"t${++nummer}","expires_in":3600,"token_type":"Bearer"}""")
                        },
                    ),
                    naa = { naa },
                )

            token.hent() shouldBe "t1"
            naa = naa.plusSeconds(3500)
            token.hent() shouldBe "t1"
            naa = naa.plusSeconds(60)
            token.hent() shouldBe "t2"
        }
}