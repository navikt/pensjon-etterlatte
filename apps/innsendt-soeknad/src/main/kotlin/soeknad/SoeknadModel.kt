package soeknad

import com.fasterxml.jackson.annotation.JsonIgnore
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadType

typealias SoeknadID = Long

data class FerdigstiltSoeknad(
    val id: SoeknadID,
    val type: SoeknadType? = null,
    val kilde: String? = null,
)

data class LagretSoeknad(
    val id: SoeknadID,
    val fnr: String,
    val payload: String,
) {
    @JsonIgnore
    var status: Status? = null
}

data class UlagretSoeknad(
    val fnr: String,
    val payload: String,
    val kilde: String,
    val type: SoeknadType? = null,
    // Innlogget bruker som sendte inn. Lik fnr når bruker søker for seg selv eller lagrer egen kladd.
    val innsender: String = fnr,
) {
    fun erPaaVegneAvAndre(): Boolean = innsender != fnr
}

data class RapportLinje(
    val status: Status,
    val kilde: String,
    val count: Long,
)

data class SlettetSoeknad(
    val id: Long,
    val fnr: String,
)

enum class Status {
    LAGRETKLADD,
    FERDIGSTILT,
    SENDT,
    ARKIVERT,
    ARKIVERINGSFEIL,
    KONVERTERT,
    SLETTET,
    UTGAATT,
    VENTERBEHANDLING,
    BEHANDLINGLAGRET,
    ;

    companion object {
        /**
         * Alle Status-IDer som indikerer at en søknad er innsendt og under maskinelt arbeid
         */
        val innsendt = listOf(FERDIGSTILT, SENDT, ARKIVERT, ARKIVERINGSFEIL, VENTERBEHANDLING, BEHANDLINGLAGRET)
    }
}

fun List<Status>.toSqlString() = joinToString { "'$it'" }

/**
 * Kildene som har lov til å kalle innsendt-soeknad. Verdien er NAIS_APP_NAME til søknadsdialogen,
 * satt av etterlatte-node-server, og må stemme med inbound-reglene i .nais/dev.yaml og prod.yaml.
 */
object Kilder {
    const val BARNEPENSJON_UI = "barnepensjon-ui"
    const val OMSTILLINGSSTOENAD_UI = "omstillingsstoenad-ui"
    const val FORLENGET_OMSTILLINGSSTOENAD_UI = "forlenget-omstillingsstoenad-ui"

    val gyldige: Set<String> = setOf(BARNEPENSJON_UI, OMSTILLINGSSTOENAD_UI, FORLENGET_OMSTILLINGSSTOENAD_UI)
}