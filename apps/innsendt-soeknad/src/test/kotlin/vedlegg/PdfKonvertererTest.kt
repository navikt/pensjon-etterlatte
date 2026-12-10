package no.nav.etterlatte.vedlegg

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary
import org.apache.pdfbox.pdmodel.PDJavascriptNameTreeNode
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

internal class PdfKonvertererTest {
    private val konverterer = PdfKonverterer(VedleggGrenser(maksSider = 3, maksPiksler = 4_000_000))

    @Test
    fun `filtype bestemmes av innholdet, ikke av endelsen`() {
        Filtype.fraInnhold(pdf(sider = 1)) shouldBe Filtype.PDF
        Filtype.fraInnhold(bilde("png")) shouldBe Filtype.PNG
        Filtype.fraInnhold(bilde("jpg")) shouldBe Filtype.JPEG
        Filtype.fraInnhold("ikke en pdf, selv om fila heter noe.pdf".toByteArray()) shouldBe null
        Filtype.fraInnhold(byteArrayOf()) shouldBe null
    }

    @Test
    fun `PDF med JavaScript, automatisk handling og innebygd fil blir renset`() {
        val ondsinnet =
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                val js = PDActionJavaScript("app.alert('hei')")
                doc.documentCatalog.setOpenAction(js)
                doc.documentCatalog.setNames(
                    PDDocumentNameDictionary(doc.documentCatalog).apply {
                        setJavascript(PDJavascriptNameTreeNode().apply { setNames(mapOf("x" to js)) })
                    },
                )
                doc.tilBytes()
            }

        val renset = konverterer.konverter(ondsinnet, Filtype.PDF)

        renset.antallSider shouldBe 1
        Loader.loadPDF(renset.pdf).use { doc ->
            doc.documentCatalog.cosObject.containsKey(COSName.OPEN_ACTION) shouldBe false
            doc.documentCatalog.names?.javaScript shouldBe null
        }
    }

    @Test
    fun `kryptert PDF avvises`() {
        val kryptert =
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                doc.protect(
                    StandardProtectionPolicy("eier", "bruker", AccessPermission()).apply {
                        encryptionKeyLength =
                            128
                    },
                )
                doc.tilBytes()
            }

        assertThrows<VedleggAvvist> { konverterer.konverter(kryptert, Filtype.PDF) }.avvisning shouldBe
            Avvisning.KRYPTERT_PDF
    }

    @Test
    fun `PDF som ikke kan leses, og PDF med for mange sider, avvises`() {
        assertThrows<VedleggAvvist> {
            konverterer.konverter("%PDF-1.7\nsøppel".toByteArray(), Filtype.PDF)
        }.avvisning shouldBe Avvisning.UGYLDIG_FIL

        assertThrows<VedleggAvvist> { konverterer.konverter(pdf(sider = 4), Filtype.PDF) }.avvisning shouldBe
            Avvisning.FOR_MANGE_SIDER
    }

    @Test
    fun `bilde blir én PDF-side uten EXIF-data`() {
        val medGps = medExif(bilde("jpg"), "GPS-POSISJON-HEMMELIG")
        medGps.inneholder("GPS-POSISJON-HEMMELIG") shouldBe true

        val pdf = konverterer.konverter(medGps, Filtype.JPEG)

        pdf.antallSider shouldBe 1
        Loader.loadPDF(pdf.pdf).use { it.numberOfPages shouldBe 1 }
        pdf.pdf.inneholder("GPS-POSISJON-HEMMELIG") shouldBe false
        pdf.pdf.inneholder("Exif") shouldBe false
    }

    @Test
    fun `PNG med gjennomsiktighet blir PDF`() {
        konverterer.konverter(bilde("png", type = BufferedImage.TYPE_INT_ARGB), Filtype.PNG).antallSider shouldBe 1
    }

    @Test
    fun `bilde med for mange piksler avvises før det dekodes`() {
        val stort = bilde("png", bredde = 2001, hoeyde = 2000)

        assertThrows<VedleggAvvist> { konverterer.konverter(stort, Filtype.PNG) }.avvisning shouldBe Avvisning.FOR_STOR
    }

    @Test
    fun `fil som later som den er et bilde, avvises`() {
        val falskPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)

        assertThrows<VedleggAvvist> { konverterer.konverter(falskPng, Filtype.PNG) }.avvisning shouldBe
            Avvisning.UGYLDIG_FIL
    }

    @Test
    fun `filnavn renses for sti og kontrolltegn og avkortes`() {
        VedleggService.rensFilnavn("C:\\Users\\ola\\studieplan.pdf") shouldBe "studieplan.pdf"
        VedleggService.rensFilnavn("../../etc/passwd") shouldBe "passwd"
        VedleggService.rensFilnavn("a\u0000b\nc.pdf") shouldBe "abc.pdf"
        VedleggService.rensFilnavn("x".repeat(300)).length shouldBe 100
        VedleggService.rensFilnavn("   ") shouldBe "dokument"
        VedleggService.rensFilnavn(null) shouldNotBe ""
    }

    companion object {
        fun pdf(sider: Int): ByteArray =
            PDDocument().use { doc ->
                repeat(sider) { doc.addPage(PDPage()) }
                doc.tilBytes()
            }

        fun bilde(
            format: String,
            bredde: Int = 40,
            hoeyde: Int = 30,
            type: Int = BufferedImage.TYPE_INT_RGB,
        ): ByteArray {
            val bilde = BufferedImage(bredde, hoeyde, type)
            return ByteArrayOutputStream().also { ImageIO.write(bilde, format, it) }.toByteArray()
        }

        /** Legger et APP1/Exif-segment rett etter SOI, slik mobilkameraer gjør. */
        fun medExif(
            jpeg: ByteArray,
            innhold: String,
        ): ByteArray {
            val data = "Exif\u0000\u0000$innhold".toByteArray(Charsets.ISO_8859_1)
            val lengde = data.size + 2
            val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (lengde shr 8).toByte(), lengde.toByte()) + data
            return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
        }

        private fun PDDocument.tilBytes() = ByteArrayOutputStream().also { save(it) }.toByteArray()

        private fun ByteArray.inneholder(tekst: String) = String(this, Charsets.ISO_8859_1).contains(tekst)
    }
}