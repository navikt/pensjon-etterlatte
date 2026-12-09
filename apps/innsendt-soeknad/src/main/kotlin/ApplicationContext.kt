package no.nav.etterlatte

import com.fasterxml.jackson.annotation.JsonInclude
import com.github.navikt.tbd_libs.rapids_and_rivers_api.RapidsConnection
import com.typesafe.config.Config
import com.typesafe.config.ConfigFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.encodedPath
import io.ktor.http.takeFrom
import io.ktor.serialization.jackson3.jackson
import io.ktor.server.config.HoconApplicationConfig
import no.nav.etterlatte.adressebeskyttelse.AdressebeskyttelseService
import no.nav.etterlatte.kafka.GcpKafkaConfig
import no.nav.etterlatte.kafka.TestProdusent
import no.nav.etterlatte.kafka.standardProducer
import no.nav.etterlatte.kodeverk.KodeverkKlient
import no.nav.etterlatte.kodeverk.KodeverkService
import no.nav.etterlatte.ktorclientauth.ClientCredentialAuthProvider
import no.nav.etterlatte.ktortokenexchange.BearerTokenAuthProvider
import no.nav.etterlatte.ktortokenexchange.TokenSupportSecurityContextMediator
import no.nav.etterlatte.mottak.KunKafkaMottak
import no.nav.etterlatte.mottak.MottakKonfig
import no.nav.etterlatte.mottak.SoeknadMottakKontekst
import no.nav.etterlatte.pdl.AdressebeskyttelseKlient
import no.nav.etterlatte.person.PersonKlient
import no.nav.etterlatte.person.PersonService
import no.nav.etterlatte.person.krr.KrrKlient
import no.nav.etterlatte.sak.SakKlient
import no.nav.etterlatte.sak.SakService
import no.nav.etterlatte.soeknad.SoeknadService
import no.nav.etterlatte.vedlegg.VedleggKonfig
import no.nav.etterlatte.vedlegg.VedleggKontekst
import soeknad.PostgresSoeknadRepository
import tools.jackson.databind.DeserializationFeature

class ApplicationContext(
    env: Map<String, String>,
) {
    private val closables = mutableListOf<() -> Unit>()
    private val config: Config = ConfigFactory.load()

    val hoconApplicationConfig = HoconApplicationConfig(config)
    val securityMediator = TokenSupportSecurityContextMediator(hoconApplicationConfig)

    val datasourceBuilder: DataSourceBuilder = DataSourceBuilder(System.getenv())
    val db: PostgresSoeknadRepository = PostgresSoeknadRepository.using(datasourceBuilder.dataSource)

    /** Settes når rapiden er bygget, før Ktor og motoren starter. */
    lateinit var rapid: RapidsConnection

    /** Null når søknadsmottak med prosessering ikke er konfigurert, som i prod. */
    val soeknadMottak: SoeknadMottakKontekst? =
        MottakKonfig.fraEnv(env)?.let { konfig ->
            SoeknadMottakKontekst(konfig, datasourceBuilder.dataSource, db, rapid = { rapid })
        }

    /** Null uten `VEDLEGG_BUCKET`, og alltid null uten søknadsmottaket, fordi vedlegg krever prosesseringsløpet. */
    val vedlegg: VedleggKontekst? =
        soeknadMottak?.let { mottak ->
            VedleggKonfig.fraEnv(env)?.let { VedleggKontekst(it, db, mottak.toggles) }
        }

    val utkastPubliserer: UtkastPubliserer

    val soeknadService: SoeknadService

    val kodeverkService: KodeverkService

    val personService: PersonService

    val sakService: SakService

    private val krrKlient: KrrKlient
    private val adressebeskyttelseService: AdressebeskyttelseService

    init {

        val minsideProducer =
            if (appIsInGCP()) {
                GcpKafkaConfig.fromEnv(env).standardProducer(env.getValue("KAFKA_UTKAST_TOPIC"))
            } else {
                TestProdusent()
            }
        utkastPubliserer = UtkastPubliserer(minsideProducer, env.getValue("SOEKNAD_DOMAIN_URL"))

        adressebeskyttelseService =
            systemPdlHttpClient()
                .also { closables.add(it::close) }
                .let {
                    AdressebeskyttelseService(
                        AdressebeskyttelseKlient(
                            it,
                            config.getString("no.nav.etterlatte.tjenester.pdl.url"),
                        ),
                    )
                }

        soeknadService =
            SoeknadService(db, utkastPubliserer, adressebeskyttelseService, soeknadMottak?.starter ?: KunKafkaMottak)

        kodeverkService =
            kodeverkHttpClient(config)
                .also { closables.add(it::close) }
                .let { KodeverkService(KodeverkKlient(it, config.getString("kodeverk.resource.url"))) }

        krrKlient =
            tokenSecuredEndpoint(config.getConfig("no.nav.etterlatte.tjenester.krr"))
                .also { closables.add(it::close) }
                .let { KrrKlient(it) }

        personService =
            tokenSecuredEndpoint(config.getConfig("no.nav.etterlatte.tjenester.pdl"))
                .also { closables.add(it::close) }
                .let { PersonService(PersonKlient(it), kodeverkService, krrKlient) }

        sakService =
            SakService(
                SakKlient(
                    httpClient =
                        httpClientClientCredentials(
                            azureAppScope = config.getString("etterlatte-api.scope"),
                        ),
                    apiUrl = config.getString("etterlatte-api.url"),
                ),
            )
    }

    private fun tokenSecuredEndpoint(endpointConfig: Config) =
        HttpClient(OkHttp) {
            install(ContentNegotiation) {
                jackson {
                    disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    changeDefaultPropertyInclusion { it.withValueInclusion(JsonInclude.Include.NON_NULL) }
                }
            }

            install(Auth) {
                providers.add(
                    BearerTokenAuthProvider(securityMediator.outgoingToken(endpointConfig.getString("audience"))),
                )
            }

            defaultRequest {
                url.takeFrom(endpointConfig.getString("url") + url.encodedPath)
            }
        }

    private fun kodeverkHttpClient(appConfig: Config) =
        httpClientClientCredentials(
            azureAppScope = "api://${appConfig.getString("kodeverk.client.id")}/.default",
        )

    // OBS: Denne klienten kaller PDL med en systembruker.
    // Informasjon fra denne klienten kan inneholde informasjon sluttbruker ikke har rett til å se.
    private fun systemPdlHttpClient() =
        httpClientClientCredentials(azureAppScope = System.getenv()["PDL_AZURE_SCOPE"]!!)
}

fun httpClientClientCredentials(
    azureAppScope: String,
    timeoutMillis: Long? = null,
) = HttpClient(OkHttp) {
    timeoutMillis?.let {
        install(HttpTimeout) {
            requestTimeoutMillis = it
            socketTimeoutMillis = it
        }
    }
    install(ContentNegotiation) {
        jackson {
            disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            changeDefaultPropertyInclusion { it.withValueInclusion(JsonInclude.Include.NON_NULL) }
        }
    }
    val env = System.getenv()

    install(Auth) {
        providers.add(
            ClientCredentialAuthProvider(
                mapOf(
                    AzureDefaultEnvVariables.AZURE_APP_CLIENT_ID.name to
                        env[AzureDefaultEnvVariables.AZURE_APP_CLIENT_ID.name]!!,
                    AzureDefaultEnvVariables.AZURE_APP_JWK.name to
                        env[AzureDefaultEnvVariables.AZURE_APP_JWK.name]!!,
                    AzureDefaultEnvVariables.AZURE_APP_WELL_KNOWN_URL.name to
                        env[AzureDefaultEnvVariables.AZURE_APP_WELL_KNOWN_URL.name]!!,
                    AzureDefaultEnvVariables.AZURE_APP_OUTBOUND_SCOPE.name to azureAppScope,
                ),
            ),
        )
    }
}

enum class AzureDefaultEnvVariables {
    AZURE_APP_CLIENT_ID,
    AZURE_APP_JWK,
    AZURE_APP_WELL_KNOWN_URL,
    AZURE_APP_OUTBOUND_SCOPE,
    ;

    fun key() = name
}

fun clusternavn(): String? = System.getenv()["NAIS_CLUSTER_NAME"]

enum class GcpEnv(
    val env: String,
) {
    PROD("prod-gcp"),
    DEV("dev-gcp"),
}

fun appIsInGCP(): Boolean =
    when (val naisClusterName = clusternavn()) {
        null -> false
        else -> GcpEnv.entries.map { it.env }.contains(naisClusterName)
    }