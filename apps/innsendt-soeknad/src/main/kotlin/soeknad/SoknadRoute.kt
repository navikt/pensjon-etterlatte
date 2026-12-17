package no.nav.etterlatte.soeknad

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import no.nav.etterlatte.fnrFromToken
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadRequest
import no.nav.etterlatte.sikkerLogg
import soeknad.Kilder
import soeknad.Status
import tools.jackson.databind.JsonNode

fun Route.soknadApi(service: SoeknadService) {
    route("/api/soeknad") {
        // Lagrer og ferdigstiller søknad
        post {
            try {
                call.application.environment.log
                    .info("SoeknadRequest mottatt!")

                val request = call.receive<SoeknadRequest>()
                val kilde = call.gyldigKilde() ?: return@post

                val ferdigstiltOK = service.sendSoeknad(fnrFromToken(), request, kilde)

                call.application.environment.log
                    .info("SoeknadRequest ferdigstilt ok: $ferdigstiltOK")
                call.respond(HttpStatusCode.OK)
            } catch (e: BadRequestException) {
                call.application.environment.log
                    .warn("Ugyldig søknadsinnhold. Se i team-logs for detaljer")
                sikkerLogg.warn("Kunne ikke lese søknadsinnhold", e)
                call.respond(HttpStatusCode.BadRequest)
            } catch (e: SoeknadConflictException) {
                call.application.environment.log
                    .warn("Bruker har allerede en innsendt søknad under arbeid", e)
                call.respond(HttpStatusCode.Conflict)
            } catch (e: Exception) {
                call.application.environment.log
                    .error("Klarte ikke å lagre søknaden(e). Se i team-logs for detaljer")
                sikkerLogg.error("Klarte ikke å lagre søknaden(e)", e)
                call.respond(HttpStatusCode.InternalServerError)
            }
        }
    }

    route("/api/kladd") {
        post {
            val kilde = call.gyldigKilde() ?: return@post
            val soeknadJson = call.receive<JsonNode>()
            try {
                val response = service.lagreKladd(fnrFromToken(), soeknadJson, kilde)
                call.application.environment.log
                    .info("Lagret ny kladd med id $response")
                call.respond(response)
            } catch (e: Exception) {
                call.application.environment.log
                    .error("Klarte ikke å lagre kladd", e)
                call.respond(HttpStatusCode.InternalServerError)
            }
        }

        get {
            val kilde = call.gyldigKilde() ?: return@get

            try {
                val soeknad = service.hentKladd(fnrFromToken(), kilde)
                if (soeknad == null) {
                    call.application.environment.log
                        .info("Forsøkte å hente kladd som ikke finnes")
                    call.respond(HttpStatusCode.NotFound)
                } else if (soeknad.status != Status.LAGRETKLADD) {
                    call.application.environment.log
                        .info("Bruker har allerede innsendt søknad under arbeid.")
                    call.respond(HttpStatusCode.Conflict)
                } else {
                    call.application.environment.log
                        .info("Kladd hentet OK")
                    call.respond(soeknad)
                }
            } catch (e: Exception) {
                call.application.environment.log
                    .error("Klarte ikke å hente kladd", e)
                call.respond(HttpStatusCode.InternalServerError)
            }
        }

        delete {
            val kilde = call.gyldigKilde() ?: return@delete
            try {
                service.slettKladd(fnrFromToken(), kilde)
                call.application.environment.log
                    .info("klarte å slette kladd")
                call.respond(HttpStatusCode.OK)
            } catch (e: Exception) {
                call.application.environment.log
                    .error("klarte ikke å slette kladd", e)
                call.respond(HttpStatusCode.InternalServerError)
            }
        }
    }
}

/**
 * Leser og validerer query-parameteren kilde. Bare søknadsdialogene i [Kilder.gyldige] har lov til å
 * kalle oss, og kilde brukes som nøkkel i databasen og mot Min side. Ved manglende eller ukjent kilde
 * svares 400 og null returneres, slik at kalleren kan avbryte.
 */
private suspend fun ApplicationCall.gyldigKilde(): String? {
    val kilde = request.queryParameters["kilde"]
    if (kilde == null || kilde !in Kilder.gyldige) {
        application.environment.log.warn("Forespørsel med manglende eller ukjent kilde avvist")
        sikkerLogg.warn("Forespørsel avvist, kilde=$kilde")
        respond(HttpStatusCode.BadRequest)
        return null
    }
    return kilde
}