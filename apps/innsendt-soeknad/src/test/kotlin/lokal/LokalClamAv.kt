package no.nav.etterlatte.lokal

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.put
import java.util.concurrent.atomic.AtomicInteger

/**
 * Stand-in for ClamAV v2 (`PUT /api/v2/scan`). EICAR-testfila gir `FOUND`, og alt annet gir `OK`.
 * [planleggFeil] gjør at de neste skanningene svarer 503 med `ERROR`, som når ClamAV er nede.
 */
class LokalClamAv {
    private val gjenstaaendeFeil = AtomicInteger(0)

    fun planleggFeil(antall: Int) = gjenstaaendeFeil.set(antall)

    fun fjernFeil() = gjenstaaendeFeil.set(0)

    fun antallPlanlagteFeil() = gjenstaaendeFeil.get()

    private fun nesteErFeil() = gjenstaaendeFeil.getAndUpdate { if (it > 0) it - 1 else 0 } > 0

    fun routes(route: Route) =
        with(route) {
            put("/fake/clamav/api/v2/scan") {
                val innhold = call.receive<ByteArray>()
                if (nesteErFeil()) {
                    return@put call.respondText(
                        """[{"filename":"","result":"ERROR","virus":"","error":"Scan failure"}]""",
                        ContentType.Application.Json,
                        HttpStatusCode.ServiceUnavailable,
                    )
                }
                val virus = String(innhold, Charsets.ISO_8859_1).contains(EICAR)
                call.respondText(
                    if (virus) {
                        """[{"filename":"","result":"FOUND","virus":"Eicar-Signature"}]"""
                    } else {
                        """[{"filename":"","result":"OK","virus":""}]"""
                    },
                    ContentType.Application.Json,
                )
            }
        }

    companion object {
        /** Standard testsignatur for antivirus. Ufarlig, men gjenkjennes som virus. */
        private const val EICAR = "EICAR-STANDARD-ANTIVIRUS-TEST-FILE"
    }
}