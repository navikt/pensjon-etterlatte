package no.nav.etterlatte.vedlegg

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.contentLength
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import no.nav.etterlatte.fnrFromToken
import org.slf4j.LoggerFactory
import java.util.UUID

private val logger = LoggerFactory.getLogger("no.nav.etterlatte.vedlegg.VedleggRoute")

/** Plass til multipart-grenser og felt rundt selve fila når `Content-Length` kontrolleres. */
private const val MULTIPART_MARGIN = 64 * 1024L

data class Feilsvar(
    val kode: String,
)

/**
 * `POST /api/vedlegg?kilde=…&dokumenttype=…` med multipart-feltet `file`, `GET /api/vedlegg?kilde=…` og
 * `DELETE /api/vedlegg/{id}?kilde=…`. Alle slår opp brukerens kladd på fnr fra tokenet og kilde, og
 * vedlegg på andre kladder gir 404.
 */
fun Route.vedleggApi(
    service: VedleggService,
    grenser: VedleggGrenser,
) {
    route("/api/vedlegg") {
        post {
            val kilde = call.request.queryParameters["kilde"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val dokumenttype =
                call.request.queryParameters["dokumenttype"]
                    ?.let { navn -> Dokumenttype.entries.firstOrNull { it.name == navn } }
                    ?: return@post call.respond(HttpStatusCode.BadRequest)

            val contentLength = call.request.contentLength()
            if (contentLength != null && contentLength > grenser.maksBytesPerFil + MULTIPART_MARGIN) {
                return@post call.respond(HttpStatusCode.PayloadTooLarge, Feilsvar(Avvisning.FOR_STOR.name))
            }
            if (!call.request.contentType().match(ContentType.MultiPart.FormData)) {
                return@post call.respond(HttpStatusCode.UnsupportedMediaType)
            }

            medFeilhaandtering {
                val fil = lesFil(grenser.maksBytesPerFil) ?: throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
                val vedlegg = service.lastOpp(fnrFromToken(), kilde, dokumenttype, fil.filnavn, fil.innhold)
                call.respond(HttpStatusCode.Created, vedlegg)
            }
        }

        get {
            val kilde = call.request.queryParameters["kilde"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            medFeilhaandtering { call.respond(service.hentVedlegg(fnrFromToken(), kilde)) }
        }

        delete("{id}") {
            val kilde = call.request.queryParameters["kilde"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
            val id =
                call.parameters["id"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@delete call.respond(HttpStatusCode.NotFound)
            medFeilhaandtering {
                service.slettVedlegg(fnrFromToken(), kilde, id)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

private class OpplastetFil(
    val filnavn: String?,
    val innhold: ByteArray,
)

private class ForStorFil : RuntimeException("Fila er over grensen")

/** Leser første filfelt `file` med en egen bytegrense, slik at grensen gjelder også uten `Content-Length`. */
private suspend fun RoutingContext.lesFil(maksBytes: Long): OpplastetFil? {
    var fil: OpplastetFil? = null
    call.receiveMultipart(formFieldLimit = maksBytes + 1).forEachPart { part ->
        try {
            if (part is PartData.FileItem && part.name == "file" && fil == null) {
                val innhold = part.provider().readRemaining(maksBytes + 1).readByteArray()
                if (innhold.size > maksBytes) throw ForStorFil()
                fil = OpplastetFil(part.originalFileName, innhold)
            }
        } finally {
            part.dispose()
        }
    }
    return fil
}

private suspend fun RoutingContext.medFeilhaandtering(block: suspend RoutingContext.() -> Unit) {
    try {
        block()
    } catch (e: VedleggAvvist) {
        call.respond(HttpStatusCode.BadRequest, Feilsvar(e.avvisning.name))
    } catch (_: ForStorFil) {
        call.respond(HttpStatusCode.PayloadTooLarge, Feilsvar(Avvisning.FOR_STOR.name))
    } catch (_: FantIkkeKladd) {
        call.respond(HttpStatusCode.NotFound)
    } catch (_: FantIkkeVedlegg) {
        call.respond(HttpStatusCode.NotFound)
    } catch (_: OpplastingErAv) {
        call.respond(HttpStatusCode.NotFound)
    } catch (_: KladdErSendtInn) {
        call.respond(HttpStatusCode.Conflict)
    } catch (_: VedleggMidlertidigUtilgjengelig) {
        call.respond(HttpStatusCode.ServiceUnavailable)
    } catch (e: Exception) {
        // Bare klassenavnet: en databasefeil kan inneholde raden med filnavnet.
        logger.error("Uventet feil i vedlegg-API (${e.javaClass.name})")
        call.respond(HttpStatusCode.InternalServerError)
    }
}