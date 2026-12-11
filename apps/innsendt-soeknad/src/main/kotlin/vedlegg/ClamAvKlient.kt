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

sealed interface Skanneresultat {
    data object Ren : Skanneresultat

    data class Virus(
        val navn: String,
    ) : Skanneresultat

    /** Skanningen ble ikke fullført. Fila avvises, og bruker kan prøve igjen. */
    data class Feil(
        val aarsak: String,
    ) : Skanneresultat
}

fun interface Virusskanner {
    suspend fun skann(innhold: ByteArray): Skanneresultat
}

/**
 * Skanner med ClamAV v2 (`PUT /api/v2/scan`). Bare 200 med `result: OK` for alle filer godtas.
 * v2 svarer 503 når skanningen feiler, i motsetning til v1, som kan svare OK uten å ha skannet.
 */
class ClamAvKlient(
    private val httpClient: HttpClient,
    private val url: String,
) : Virusskanner {
    override suspend fun skann(innhold: ByteArray): Skanneresultat =
        try {
            val svar =
                httpClient.put(url) {
                    contentType(ContentType.Application.OctetStream)
                    setBody(innhold)
                }
            tolk(svar.status, svar.bodyAsText())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Skanneresultat.Feil("Kall til ClamAV feilet (${e.javaClass.simpleName})")
        }

    internal fun tolk(
        status: HttpStatusCode,
        body: String,
    ): Skanneresultat {
        if (status != HttpStatusCode.OK) return Skanneresultat.Feil("ClamAV svarte ${status.value}")

        val filer = runCatching { mapper.readTree(body) }.getOrNull()
        if (filer == null || !filer.isArray || filer.isEmpty) return Skanneresultat.Feil("Ugyldig svar fra ClamAV")

        val resultater =
            (0 until filer.size()).map { i ->
                val fil = filer.get(i)
                fil.path("result").asString("").uppercase() to fil.path("virus").asString("")
            }
        return when {
            resultater.any { (resultat) -> resultat == "FOUND" } -> {
                Skanneresultat.Virus(resultater.first { (resultat) -> resultat == "FOUND" }.second)
            }

            resultater.all { (resultat) -> resultat == "OK" } -> {
                Skanneresultat.Ren
            }

            else -> {
                Skanneresultat.Feil("ClamAV svarte ${resultater.joinToString { it.first }}")
            }
        }
    }
}