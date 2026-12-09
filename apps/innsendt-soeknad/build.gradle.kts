plugins {
    id("etterlatte.common")
}

dependencies {
    implementation(libs.etterlatte.common)
    implementation(project(":libs:utils"))
    implementation(project(":libs:etterlatte-funksjonsbrytere"))

    implementation(libs.prosessering.core)
    implementation(libs.prosessering.postgres)

    implementation(libs.database.hikari.cp)
    implementation(libs.database.flyway.core)
    implementation(libs.database.flyway.postgres)
    implementation(libs.database.postgresql)

    implementation(libs.ktor.serialization.jackson3)
    implementation(libs.ktor.client.cio.jvm)
    implementation(libs.navfelles.rapids.and.rivers)

    implementation(libs.ktor.okhttp)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.client.auth)
    implementation(libs.ktor.auth)
    implementation(libs.ktor.server.metrics.micrometer)
    implementation(libs.ktor.serialization.jackson3)
    implementation(libs.ktor.client.content.negotiation)

    implementation(libs.micrometer.prometheus)

    implementation(libs.pdfbox)

    implementation(libs.navfelles.token.client.core)
    implementation(libs.navfelles.token.validation.ktor)

    testImplementation(testFixtures(project(":libs:utils")))
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.postgresql)

    testImplementation(libs.jupiter.engine)
    testImplementation(libs.ktor.servertests)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mockk)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.test.navfelles.rapidsandriversktor)
}
// Kjører søknadsmottaket lokalt med Postgres i Testcontainers og fakes for Gjenny, dokarkiv og Kafka.
// Se «Kjøre søknadsmottaket lokalt» i README.md. Krever Docker.
tasks.register<JavaExec>("runLokalt") {
    group = "application"
    description = "Kjører innsendt-soeknad med søknadsmottaket lokalt"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("no.nav.etterlatte.lokal.LokalMottakKt")
}