import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import no.nav.etterlatte.DataSourceBuilder
import no.nav.etterlatte.JournalpostSkrevet
import no.nav.etterlatte.SoeknadPubliserer
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadType
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.testcontainers.containers.PostgreSQLContainer
import soeknad.PostgresSoeknadRepository
import soeknad.SoeknadID
import soeknad.UlagretSoeknad
import java.sql.ResultSet
import java.sql.SQLException
import javax.sql.DataSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SkjemaMigreringTest {
    private val tomDatabase = PostgreSQLContainer<Nothing>("postgres:18")
    private val gammelDatabase = PostgreSQLContainer<Nothing>("postgres:18")

    private val nais = mapOf("NAIS_CLUSTER_NAME" to "test")
    private lateinit var nyDatabase: DataSourceBuilder
    private val tom: DataSource get() = nyDatabase.dataSource

    private val laasteSjekksummer =
        mapOf(
            "10" to -753812187,
            "11" to -938557601,
            "12" to -1130728369,
            "13" to 609115650,
        )

    @BeforeAll
    fun beforeAll() {
        nyDatabase = opprettDatabase(tomDatabase)
        nyDatabase.migrate()
    }

    @AfterAll
    fun afterAll() {
        tomDatabase.stop()
        gammelDatabase.stop()
    }

    @Test
    fun `alle migreringene kjører fra tom database, og Kafka-løpet virker uendret`() {
        tom.versjoner().take(13) shouldContainExactly (1..13).map(Int::toString)
        tom.sjekksummer() shouldBe laasteSjekksummer

        val repo = PostgresSoeknadRepository.using(tom)
        val id =
            repo.ferdigstillSoeknad(
                UlagretSoeknad("11111111111", PAYLOAD, "omstillingsstoenad-ui", SoeknadType.OMSTILLINGSSTOENAD),
            )
        tom.mottaksflyt(id) shouldBeIn listOf(null, "KAFKA")

        kafkaLoepet(tom, id)

        nyDatabase.migrate().migrationsExecuted shouldBe 0
    }

    @Test
    fun `V10–V13 legger til uten å røre gamle rader`() {
        val dsb = opprettDatabase(gammelDatabase)
        val ds = dsb.dataSource
        Flyway
            .configure()
            .dataSource(ds)
            .locations("db/migration", "db/gcp")
            .target("9")
            .load()
            .migrate()
        ds.versjoner() shouldContainExactly (1..9).map(Int::toString)

        val kladd = ds.gammelSoeknad("LAGRETKLADD")
        val ferdigstilt = ds.gammelSoeknad("FERDIGSTILT")
        val sendt = ds.gammelSoeknad("FERDIGSTILT", "SENDT")
        val arkivert = ds.gammelSoeknad("FERDIGSTILT", "SENDT", "ARKIVERT")
        val foer = ds.raderFraV9()

        dsb.migrate()

        ds.versjoner().take(13) shouldContainExactly (1..13).map(Int::toString)
        ds.raderFraV9() shouldBe foer
        listOf(kladd, ferdigstilt, sendt, arkivert).forEach { ds.mottaksflyt(it) shouldBe null }

        PostgresSoeknadRepository.using(ds).usendteSoeknader().map { it.id } shouldContainExactly listOf(ferdigstilt)
        kafkaLoepet(ds, ferdigstilt)
        ds.liste("SELECT soeknad_id FROM innhold ORDER BY soeknad_id") { getLong(1) } shouldBe listOf(kladd, sendt)
    }

    @Test
    fun `triggeren slår bare til når en satt mottaksflyt endres`() {
        val id =
            PostgresSoeknadRepository
                .using(tom)
                .ferdigstillSoeknad(UlagretSoeknad("22222222222", PAYLOAD, "omstillingsstoenad-ui"))

        tom.kjoer("UPDATE soeknad SET mottaksflyt = 'KAFKA' WHERE id = $id")
        tom.kjoer("UPDATE soeknad SET type = 'OMSTILLINGSSTOENAD', kilde = 'omstillingsstoenad-ui' WHERE id = $id")
        tom.kjoer("UPDATE soeknad SET mottaksflyt = 'KAFKA' WHERE id = $id")

        assertThrows<SQLException> {
            tom.kjoer("UPDATE soeknad SET mottaksflyt = 'PROSESSERING' WHERE id = $id")
        }.message shouldContain "kan ikke endres"
        assertThrows<SQLException> {
            tom.kjoer("UPDATE soeknad SET mottaksflyt = NULL WHERE id = $id")
        }.message shouldContain "kan ikke endres"
        tom.mottaksflyt(id) shouldBe "KAFKA"
    }

    @Test
    fun `cloudsqliamuser kan lese prosesseringstabellene, men ikke vedlegg`() {
        tom.kjoer("CREATE USER personaluser WITH PASSWORD 'password'")
        tom.kjoer("GRANT cloudsqliamuser TO personaluser")

        val personlig =
            DataSourceBuilder(
                mapOf(
                    "DB_HOST" to tomDatabase.host,
                    "DB_PORT" to tomDatabase.firstMappedPort.toString(),
                    "DB_DATABASE" to tomDatabase.databaseName,
                    "DB_USERNAME" to "personaluser",
                    "DB_PASSWORD" to "password",
                ),
            ).dataSource

        listOf("prosessering_task", "prosessering_task_hendelse", "soeknad_mottak", "soeknad").forEach {
            personlig.kjoer("SELECT count(*) FROM $it")
        }
        assertThrows<SQLException> { personlig.kjoer("SELECT count(*) FROM vedlegg") }
            .message shouldContain "permission denied"
        assertThrows<SQLException> { personlig.kjoer("INSERT INTO prosessering_task (type) VALUES ('X')") }
            .message shouldContain "permission denied"
    }

    /** Det PubliserTilstandJobb og JournalpostSkrevet gjør: publiser, arkiver og slett innholdet. */
    private fun kafkaLoepet(
        ds: DataSource,
        id: SoeknadID,
    ) {
        val repo = PostgresSoeknadRepository.using(ds)
        val rapid = TestRapid().apply { JournalpostSkrevet(this, repo) }

        ds.kjoer("UPDATE soeknad SET opprettet = opprettet - interval '2 minutes' WHERE id = $id")
        SoeknadPubliserer(rapid, repo).publiser(repo.usendteSoeknader().single { it.id == id })
        rapid.inspektør
            .message(0)
            .path("@event_name")
            .asString() shouldBe "soeknad_innsendt"
        ds.sisteStatus(id) shouldBe "SENDT"

        rapid.sendTestMessage(testMessage(journalpost = 123, soeknad = id, dokumentInfoId = 456))
        ds.sisteStatus(id) shouldBe "ARKIVERT"

        repo.slettArkiverteSoeknader()
        ds.liste("SELECT 1 FROM innhold WHERE soeknad_id = $id") { getInt(1) } shouldBe emptyList()
        ds.liste("SELECT 1 FROM soeknad WHERE id = $id") { getInt(1) } shouldBe listOf(1)
    }

    private fun DataSource.kjoer(sql: String) {
        connection.use { connection ->
            connection.createStatement().use { it.execute(sql) }
        }
    }

    private fun opprettDatabase(container: PostgreSQLContainer<Nothing>): DataSourceBuilder =
        opprettInMemoryDatabase(container, nais, shouldMigrate = false).dsb.apply {
            dataSource.kjoer("CREATE ROLE cloudsqliamuser")
        }

    private fun DataSource.versjoner(): List<String> =
        liste("SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank") { getString(1) }

    private fun DataSource.sjekksummer(): Map<String, Int> =
        liste("SELECT version, checksum FROM flyway_schema_history WHERE version IN ('10', '11', '12', '13')") {
            getString(1) to getInt(2)
        }.toMap()

    private fun DataSource.mottaksflyt(id: SoeknadID): String? =
        liste("SELECT mottaksflyt FROM soeknad WHERE id = $id") { getString(1) }.single()

    private fun DataSource.sisteStatus(id: SoeknadID): String =
        liste("SELECT status_id FROM hendelse WHERE soeknad_id = $id ORDER BY id DESC LIMIT 1") {
            getString(1)
        }.single()

    private fun DataSource.raderFraV9(): Map<String, List<String>> =
        mapOf(
            "soeknad" to liste("SELECT to_jsonb(s) - 'mottaksflyt' FROM soeknad s ORDER BY id") { getString(1) },
            "innhold" to liste("SELECT to_jsonb(i) FROM innhold i ORDER BY soeknad_id") { getString(1) },
            "hendelse" to liste("SELECT to_jsonb(h) FROM hendelse h ORDER BY id") { getString(1) },
        )

    private fun DataSource.gammelSoeknad(vararg statuser: String): SoeknadID =
        connection.use { c ->
            val id =
                c.createStatement().use { statement ->
                    statement
                        .executeQuery(
                            "INSERT INTO soeknad (kilde, type, opprettet) " +
                                "VALUES ('omstillingsstoenad-ui', 'OMSTILLINGSSTOENAD', now() - interval '1 day') " +
                                "RETURNING id",
                        ).use {
                            check(it.next()) { "INSERT returnerte ingen søknads-ID" }
                            it.getLong(1)
                        }
                }
            c.prepareStatement("INSERT INTO innhold (soeknad_id, fnr, payload) VALUES (?, ?, ?)").use {
                it.setLong(1, id)
                it.setString(2, "3333333${id.toString().padStart(4, '0')}")
                it.setString(3, PAYLOAD)
                it.executeUpdate()
            }
            statuser.forEach { status ->
                c.prepareStatement("INSERT INTO hendelse (soeknad_id, status_id, payload) VALUES (?, ?, '{}')").use {
                    it.setLong(1, id)
                    it.setString(2, status)
                    it.executeUpdate()
                }
            }
            id
        }

    private fun <T> DataSource.liste(
        sql: String,
        mapper: ResultSet.() -> T,
    ): List<T> =
        connection.use { c ->
            c.createStatement().use { s ->
                s.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.mapper()) } }
            }
        }

    private companion object {
        const val PAYLOAD = """{"type":"OMSTILLINGSSTOENAD"}"""
    }
}