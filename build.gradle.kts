import com.github.jk1.license.render.InventoryReportRenderer
import com.github.jk1.license.render.JsonReportRenderer
import com.github.jk1.license.render.ReportRenderer
import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
    alias(libs.plugins.license) apply true
}

licenseReport {
    renderers = arrayOf<ReportRenderer>(JsonReportRenderer(), InventoryReportRenderer())
    allowedLicensesFile = File("$projectDir/buildSrc/akseptable-lisenser.json")
}

subprojects.forEach { sub ->
    sub.repositories {
        mavenCentral()
        maven {
            url = uri("https://maven.pkg.github.com/navikt/pensjon-etterlatte-libs")
            credentials {
                username = "token"
                password = System.getenv("GITHUB_TOKEN")
            }
        }
        maven {
            url = uri("https://maven.pkg.github.com/navikt/efterlatte-prosessering")
            content {
                includeModule("no.nav.efterlatte", "prosessering-core")
                includeModule("no.nav.efterlatte", "prosessering-postgres")
            }
            credentials {
                username = "x-access-token"
                password = System.getenv("READER_TOKEN") ?: System.getenv("GITHUB_TOKEN")
            }
        }
    }
    sub.tasks {
        withType<Test> {
            useJUnitPlatform()
            testLogging {
                events(TestLogEvent.PASSED, TestLogEvent.SKIPPED, TestLogEvent.FAILED)
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
}