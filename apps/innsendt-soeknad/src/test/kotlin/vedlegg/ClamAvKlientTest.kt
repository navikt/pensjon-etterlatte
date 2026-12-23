package no.nav.etterlatte.vedlegg

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

internal class ClamAvKlientTest {
    private fun klient(
        status: HttpStatusCode = HttpStatusCode.OK,
        body: String,
    ) = ClamAvKlient(
        HttpClient(
            MockEngine { request ->
                request.method shouldBe HttpMethod.Put
                respond(body, status)
            },
        ),
        "http://clamav.nais-system/api/v2/scan",
    )

    private fun skann(klient: ClamAvKlient) = runBlocking { klient.scanFil("innhold".toByteArray()) }

    @Test
    fun `ren fil godtas`() {
        skann(klient(body = """[{"filename":"fil","result":"OK","virus":""}]""")) shouldBe scanResultat.CleanFil
    }

    @Test
    fun `virus gir funn med navn`() {
        skann(klient(body = """[{"filename":"fil","result":"FOUND","virus":"Eicar-Signature"}]""")) shouldBe
            scanResultat.Virus("Eicar-Signature")
    }

    @Test
    fun `første virusfunn returneres selv om en annen del av skanningen feilet`() {
        val body =
            """
            [
              {"result":"ERROR"},
              {"result":"FOUND","virus":"første funn"},
              {"result":"FOUND","virus":"andre funn"}
            ]
            """.trimIndent()

        skann(klient(body = body)) shouldBe scanResultat.Virus("første funn")
    }

    @Test
    fun `alt annet enn OK fra ClamAV gir feil`() {
        skann(klient(HttpStatusCode.ServiceUnavailable, """[{"result":"ERROR","error":"Scan failure"}]"""))
            .shouldBeInstanceOf<scanResultat.Feil>()
        skann(
            klient(body = """[{"result":"ERROR","error":"Invalid response"}]"""),
        ).shouldBeInstanceOf<scanResultat.Feil>()
        skann(klient(body = "[]")).shouldBeInstanceOf<scanResultat.Feil>()
        skann(klient(body = "ikke json")).shouldBeInstanceOf<scanResultat.Feil>()
    }

    @Test
    fun `timeout gir feil, ikke ren fil`() {
        val treg =
            ClamAvKlient(
                HttpClient(
                    MockEngine {
                        delay(5_000)
                        respond("""[{"result":"OK"}]""")
                    },
                ) { install(HttpTimeout) { requestTimeoutMillis = 50 } },
                "http://clamav",
            )

        skann(treg).shouldBeInstanceOf<scanResultat.Feil>()
    }
}