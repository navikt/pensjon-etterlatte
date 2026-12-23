package no.nav.etterlatte.vedlegg

import io.ktor.client.HttpClient
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import no.nav.etterlatte.mapper
import kotlin.coroutines.cancellation.CancellationException

sealed interface scanResultat {
    data object CleanFil : scanResultat

    data class Virus(
        val navn: String,
    ) : scanResultat

    /** Skanningen ble ikke fullført. Filen avvises og bruker kan prøve igjen. */
    data class Feil(
        val aarsak: String,
    ) : scanResultat
}

fun interface VirusScanner {
    suspend fun scanFil(innhold: ByteArray): scanResultat
}

/**
 * Skanner med ClamAV v2 (`PUT /api/v2/scan`). Bare 200 med `result: OK` for alle filer godtas.
 * v2 svarer 503 når skanningen feiler, i motsetning til v1, som kan svare OK uten å ha skannet.
 */
class ClamAvKlient(
    private val httpClient: HttpClient,
    private val url: String,
) : VirusScanner {
    override suspend fun scanFil(innhold: ByteArray): scanResultat =
        try {
            val svar =
                httpClient.put(url) {
                    contentType(ContentType.Application.OctetStream)
                    setBody(innhold)
                }
            interpret(svar.status, svar.bodyAsText())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            scanResultat.Feil("Kall mot ClamAV feilet (${e.javaClass.simpleName})")
        }

    internal fun interpret(
        status: HttpStatusCode,
        body: String,
    ): scanResultat {
        if (status != HttpStatusCode.OK) return scanResultat.Feil("ClamAV svarte ${status.value}")

        val filer = runCatching { mapper.readTree(body) }.getOrNull()
        if (filer == null || !filer.isArray || filer.isEmpty) return scanResultat.Feil("Ugyldig svar fra ClamAV")

        val resultater =
            (0 until filer.size()).map { i ->
                val fil = filer.get(i)
                fil.path("result").asString("").uppercase() to fil.path("virus").asString("")
            }
        val funn = resultater.firstOrNull { [resultat] -> resultat == "FOUND" }
        if (funn != null) return scanResultat.Virus(funn.second)
        if (resultater.all { [resultat] -> resultat == "OK" }) return scanResultat.CleanFil

        return scanResultat.Feil("ClamAV svarte ${resultater.joinToString { it.first }}")
    }
}