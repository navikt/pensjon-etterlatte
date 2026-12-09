package no.nav.etterlatte.lokal

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import no.nav.etterlatte.libs.common.person.Foedselsnummer
import no.nav.etterlatte.mapper
import no.nav.etterlatte.toJson
import tools.jackson.databind.JsonNode
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Systemene som er erstattet av fakes lokalt. Navnet brukes i `/lokal/feil/{system}`. */
enum class FakeSystem {
    GJENNY_KONTEKST,
    GJENNY_OVERLEVERING,
    DOKARKIV,
    PDFGEN,
    CLAMAV,
}

/**
 * En planlagt feil. [taptSvar] betyr at effekten utføres (journalpost eller oppgave lagres), men at svaret
 * er en feil. Det simulerer et svar som går tapt etter at systemet har gjort jobben.
 */
data class PlanlagtFeil(
    var gjenstaar: Int,
    val status: Int,
    val taptSvar: Boolean,
)

data class FakeOverlevering(
    val request: JsonNode,
    val oppgaveId: String,
)

/**
 * Enkle stand-ins for etterlatte-api (Gjenny), dokarkiv, ey-pdfgenrs og ClamAV. De følger kontraktene og
 * idempotensreglene til de ekte systemene, men har ingen faglogikk utover det mottaket trenger.
 */
class LokaleSystemer {
    private val sakTeller = AtomicLong(1000)
    private val journalpostTeller = AtomicLong(500_000)
    private val saker = ConcurrentHashMap<String, Long>()
    private val feil = ConcurrentHashMap<FakeSystem, PlanlagtFeil>()

    val overleveringer = ConcurrentHashMap<String, FakeOverlevering>()
    val journalposter = ConcurrentHashMap<String, JsonNode>()

    /** Arkiv-PDF per journalpostId, så PDF-en fra ey-pdfgenrs kan åpnes lokalt. */
    val arkivPdf = ConcurrentHashMap<String, ByteArray>()

    @Volatile var tvingUkjentBruker = false

    fun planleggFeil(
        system: FakeSystem,
        feil: PlanlagtFeil,
    ) {
        this.feil[system] = feil
    }

    fun fjernFeil() = feil.clear()

    fun status() =
        mapOf(
            "planlagteFeil" to feil,
            "tvingUkjentBruker" to tvingUkjentBruker,
            "saker" to saker.size,
            "journalposter" to journalposter.mapValues { it.value["journalpostId"].asString() },
            "overleveringer" to overleveringer.mapValues { it.value.oppgaveId },
        )

    /** Gir planlagt feil for systemet og teller ned. Null betyr at kallet skal lykkes. */
    private fun nesteFeil(system: FakeSystem): PlanlagtFeil? =
        synchronized(feil) {
            val planlagt = feil[system] ?: return null
            planlagt.gjenstaar--
            if (planlagt.gjenstaar <= 0) feil.remove(system)
            planlagt
        }

    fun routes(route: Route) =
        with(route) {
            route("/fake") {
                post("/etterlatte-api/api/soeknad/mottak/journalfoeringskontekst") {
                    val request = mapper.readTree(call.receiveText())
                    nesteFeil(FakeSystem.GJENNY_KONTEKST)?.let { return@post feilsvar(it) }
                    val fnr = request.path("foedselsnummer").takeIf { it.isString }?.asString()
                    val gyldig = fnr != null && runCatching { Foedselsnummer.isValid(fnr) }.getOrDefault(false)
                    val svar =
                        if (tvingUkjentBruker || !gyldig) {
                            mapOf(
                                "ukjentBruker" to true,
                                "sakId" to null,
                                "sakType" to "OMSTILLINGSSTOENAD",
                                "tema" to "EYO",
                                "journalfoerendeEnhet" to "4808",
                            )
                        } else {
                            mapOf(
                                "ukjentBruker" to false,
                                "sakId" to saker.computeIfAbsent(fnr!!) { sakTeller.incrementAndGet() },
                                "sakType" to "OMSTILLINGSSTOENAD",
                                "tema" to "EYO",
                                "journalfoerendeEnhet" to "4817",
                            )
                        }
                    call.respondText(svar.toJson(), ContentType.Application.Json)
                }

                post("/etterlatte-api/api/soeknad/mottak/overlevering") {
                    val request = mapper.readTree(call.receiveText())
                    val planlagt = nesteFeil(FakeSystem.GJENNY_OVERLEVERING)
                    if (planlagt != null && !planlagt.taptSvar) return@post feilsvar(planlagt)

                    val noekkel = request["mottaksnoekkel"].asString()
                    val overlevering =
                        synchronized(overleveringer) {
                            overleveringer.getOrPut(noekkel) { FakeOverlevering(request, UUID.randomUUID().toString()) }
                        }
                    if (overlevering.request != request) {
                        return@post call.respondText(
                            """{"detail":"Søknaden $noekkel er allerede overlevert med annet innhold"}""",
                            ContentType.Application.Json,
                            HttpStatusCode.Conflict,
                        )
                    }
                    planlagt?.let { return@post feilsvar(it) }
                    call.respondText(
                        mapOf(
                            "mottaksnoekkel" to noekkel,
                            "sakId" to request["sakId"].asLong(),
                            "journalpostId" to request["journalpostId"].asString(),
                            "oppgaveId" to overlevering.oppgaveId,
                        ).toJson(),
                        ContentType.Application.Json,
                    )
                }

                post("/dokarkiv/rest/journalpostapi/v1/journalpost") {
                    val request = mapper.readTree(call.receiveText())
                    val planlagt = nesteFeil(FakeSystem.DOKARKIV)
                    if (planlagt != null && !planlagt.taptSvar) return@post feilsvar(planlagt)

                    val referanse = request["eksternReferanseId"].asString()
                    val ferdigstilt = call.request.queryParameters["forsoekFerdigstill"] == "true"
                    var finnesFraFoer = true
                    val journalpost =
                        journalposter.computeIfAbsent(referanse) {
                            finnesFraFoer = false
                            val id = journalpostTeller.incrementAndGet()
                            mapper.readTree(
                                mapOf(
                                    "journalpostId" to id.toString(),
                                    "journalpostferdigstilt" to ferdigstilt,
                                    "dokumenter" to listOf(mapOf("dokumentInfoId" to "${id}1")),
                                ).toJson(),
                            )
                        }
                    request
                        .path("dokumenter")
                        .path(0)
                        .path("dokumentvarianter")
                        .firstOrNull { it.path("variantformat").asString() == "ARKIV" }
                        ?.let {
                            arkivPdf[journalpost["journalpostId"].asString()] =
                                Base64.getDecoder().decode(it["fysiskDokument"].asString())
                        }
                    planlagt?.let { return@post feilsvar(it) }
                    // Som dokarkiv: 409 med eksisterende journalpost når eksternReferanseId er brukt før.
                    call.respondText(
                        journalpost.toString(),
                        ContentType.Application.Json,
                        if (finnesFraFoer) HttpStatusCode.Conflict else HttpStatusCode.Created,
                    )
                }

                post("/pdfgen/api/v1/genpdf/{app}/{mal}") {
                    call.receiveText()
                    nesteFeil(FakeSystem.PDFGEN)?.let { return@post feilsvar(it) }
                    call.respondBytes(FAKE_PDF, ContentType.Application.Pdf)
                }

                // Som ClamAV v2: 200 med FOUND for EICAR-testfila, ellers OK. Planlagt feil gir 503 med ERROR.
                put("/clamav/api/v2/scan") {
                    val innhold = call.receive<ByteArray>()
                    nesteFeil(FakeSystem.CLAMAV)?.let {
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

                get("/status") { call.respond(status()) }

                get("/dokarkiv/{journalpostId}/pdf") {
                    val pdf =
                        arkivPdf[call.parameters["journalpostId"]] ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondBytes(pdf, ContentType.Application.Pdf)
                }
            }
        }

    private suspend fun RoutingContext.feilsvar(feil: PlanlagtFeil) =
        call.respondText(
            """{"detail":"Planlagt feil fra lokal fake"}""",
            ContentType.Application.Json,
            HttpStatusCode.fromValue(feil.status),
        )

    companion object {
        /** Minste PDF-hode. Nok for journalføringen lokalt, ikke en lesbar PDF. */
        val FAKE_PDF = "%PDF-1.4\n%%EOF\n".toByteArray()

        /** Standard testsignatur for antivirus. Ufarlig, men gjenkjennes som virus. */
        private const val EICAR = "EICAR-STANDARD-ANTIVIRUS-TEST-FILE"
    }
}