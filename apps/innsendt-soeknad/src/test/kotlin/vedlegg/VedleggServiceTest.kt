package no.nav.etterlatte.vedlegg

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test

internal class VedleggServiceTest {
    @Test
    fun `filnavn renses for sti og kontrolltegn og avkortes`() {
        VedleggService.rensFilnavn("C:\\Users\\ola\\studieplan.pdf") shouldBe "studieplan.pdf"
        VedleggService.rensFilnavn("../../etc/passwd") shouldBe "passwd"
        VedleggService.rensFilnavn("a\u0000b\nc.pdf") shouldBe "abc.pdf"
        VedleggService.rensFilnavn("x".repeat(300)).length shouldBe 100
        VedleggService.rensFilnavn("   ") shouldBe "dokument"
        VedleggService.rensFilnavn(null) shouldNotBe ""
    }
}