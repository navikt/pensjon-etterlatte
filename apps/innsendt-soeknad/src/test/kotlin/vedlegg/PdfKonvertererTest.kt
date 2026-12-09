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
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
    fun `mobilbilde med EXIF-orientering 6 blir staaende riktig vei, uten EXIF`() {
        // Kameraet lagrer pikslene liggende, med toppen av motivet til venstre. Orientering 6 betyr at bildet
        // skal roteres 90 grader med klokka for å stå riktig. Toppen er rød og resten blå.
        val liggende =
            BufferedImage(120, 40, BufferedImage.TYPE_INT_RGB).apply {
                createGraphics().run {
                    color = Color.BLUE
                    fillRect(0, 0, 120, 40)
                    color = Color.RED
                    fillRect(0, 0, 40, 40)
                    dispose()
                }
            }
        val mobilbilde = medExifOrientering(jpeg(liggende), orientering = 6, ekstra = "GPS-POSISJON-HEMMELIG")
        ExifOrientering.fraJpeg(mobilbilde) shouldBe 6

        val pdf = konverterer.konverter(mobilbilde, Filtype.JPEG)

        val side = bildetPaaSiden(pdf.pdf)
        side.width shouldBe 40
        side.height shouldBe 120
        Color(side.getRGB(20, 20)).erRoed() shouldBe true
        Color(side.getRGB(20, 100)).erBlaa() shouldBe true
        pdf.pdf.inneholder("GPS-POSISJON-HEMMELIG") shouldBe false
        pdf.pdf.inneholder("Exif") shouldBe false
    }

    @Test
    fun `alle åtte EXIF-orienteringer snur bildet riktig`() {
        // Hver piksel har sin egen farge, så vi kan se hvor den havner.
        fun farge(
            x: Int,
            y: Int,
        ) = x * 16 + y + 1

        val bilde =
            BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB).apply {
                for (x in 0 until 3) for (y in 0 until 2) setRGB(x, y, farge(x, y))
            }

        // Pikselen øverst til venstre etter rotasjon, og om bredde og høyde bytter plass.
        val forventet =
            mapOf(
                1 to (farge(0, 0) to false),
                2 to (farge(2, 0) to false),
                3 to (farge(2, 1) to false),
                4 to (farge(0, 1) to false),
                5 to (farge(0, 0) to true),
                6 to (farge(0, 1) to true),
                7 to (farge(2, 1) to true),
                8 to (farge(2, 0) to true),
            )
        forventet.forEach { (orientering, svar) ->
            val (oeverstTilVenstre, byttet) = svar
            val rotert = with(ExifOrientering) { bilde.medOrientering(orientering) }
            (rotert.getRGB(0, 0) and 0xFFFFFF) shouldBe oeverstTilVenstre
            (rotert.width to rotert.height) shouldBe (if (byttet) 2 to 3 else 3 to 2)
        }
    }

    @Test
    fun `EXIF-orientering leses i begge byterekkefølger, og mangler eller feil gir normal`() {
        val jpeg = bilde("jpg")

        ExifOrientering.fraJpeg(medExifOrientering(jpeg, orientering = 8, littleEndian = true)) shouldBe 8
        ExifOrientering.fraJpeg(medExifOrientering(jpeg, orientering = 3, littleEndian = false)) shouldBe 3
        ExifOrientering.fraJpeg(jpeg) shouldBe 1
        ExifOrientering.fraJpeg(medExif(jpeg, "ikke gyldig TIFF")) shouldBe 1
        ExifOrientering.fraJpeg(medExifOrientering(jpeg, orientering = 6).copyOf(24)) shouldBe 1
        ExifOrientering.fraJpeg(medExifOrientering(jpeg, orientering = 9)) shouldBe 1
        ExifOrientering.fraJpeg(bilde("png")) shouldBe 1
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

        fun jpeg(bilde: BufferedImage): ByteArray =
            ByteArrayOutputStream().also { ImageIO.write(bilde, "jpg", it) }.toByteArray()

        /** Legger et ekte APP1/Exif-segment med orienteringen rett etter SOI, slik mobilkameraer gjør. */
        fun medExifOrientering(
            jpeg: ByteArray,
            orientering: Int,
            littleEndian: Boolean = false,
            ekstra: String = "",
        ): ByteArray {
            val tiff =
                ByteBuffer
                    .allocate(26)
                    .order(if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
                    .put((if (littleEndian) "II" else "MM").toByteArray(Charsets.US_ASCII))
                    .putShort(42)
                    .putInt(8)
                    .putShort(1)
                    .putShort(0x0112)
                    .putShort(3)
                    .putInt(1)
                    .putShort(orientering.toShort())
                    .putShort(0)
                    .putInt(0)
                    .array()
            val data =
                "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + tiff + ekstra.toByteArray(Charsets.ISO_8859_1)
            val lengde = data.size + 2
            val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (lengde shr 8).toByte(), lengde.toByte()) + data
            return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
        }

        private fun bildetPaaSiden(pdf: ByteArray): BufferedImage =
            Loader.loadPDF(pdf).use { doc ->
                val ressurser = doc.getPage(0).resources
                (ressurser.getXObject(ressurser.xObjectNames.single()) as PDImageXObject).image
            }

        private fun Color.erRoed() = red > 200 && green < 80 && blue < 80

        private fun Color.erBlaa() = blue > 200 && red < 80 && green < 80

        private fun PDDocument.tilBytes() = ByteArrayOutputStream().also { save(it) }.toByteArray()

        private fun ByteArray.inneholder(tekst: String) = String(this, Charsets.ISO_8859_1).contains(tekst)
    }
}