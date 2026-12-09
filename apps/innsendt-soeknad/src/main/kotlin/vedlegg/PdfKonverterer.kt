package no.nav.etterlatte.vedlegg

import no.nav.etterlatte.vedlegg.ExifOrientering.medOrientering
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFileAttachment
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class Filtype {
    PDF,
    PNG,
    JPEG,
    ;

    companion object {
        private val PNG_SIGNATUR = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        private val JPEG_SIGNATUR = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        private val PDF_SIGNATUR = "%PDF-".toByteArray(Charsets.US_ASCII)

        /** Finner filtypen fra innholdet. Filendelse og `Content-Type` fra nettleseren brukes ikke. */
        fun fraInnhold(innhold: ByteArray): Filtype? =
            when {
                innhold.starterMed(PNG_SIGNATUR) -> PNG

                innhold.starterMed(JPEG_SIGNATUR) -> JPEG

                // PDF-standarden tillater søppel før headeren, men bare i den første kilobyten.
                innhold.inneholderFoer(PDF_SIGNATUR, 1024) -> PDF

                else -> null
            }

        private fun ByteArray.starterMed(signatur: ByteArray) =
            size >= signatur.size && signatur.indices.all { this[it] == signatur[it] }

        private fun ByteArray.inneholderFoer(
            signatur: ByteArray,
            grense: Int,
        ) = (0..min(size - signatur.size, grense - signatur.size)).any { start ->
            signatur.indices.all { this[start + it] == signatur[it] }
        }
    }
}

data class KonvertertFil(
    val pdf: ByteArray,
    val antallSider: Int,
)

/**
 * Gjør opplastede filer om til PDF som kan journalføres. Bilder dekodes og legges på en A4-side, slik at
 * EXIF-data som GPS-posisjon forsvinner. JPEG roteres etter EXIF-orienteringen, så mobilbilder står riktig vei.
 * PDF-er må kunne åpnes og ikke være krypterte, og aktivt innhold fjernes.
 *
 * Unntak fra PDFBox og ImageIO kan inneholde biter av fila, så de blir aldri med videre. Bare koden i [VedleggAvvist].
 */
class PdfKonverterer(
    private val grenser: VedleggGrenser,
) {
    fun konverter(
        innhold: ByteArray,
        filtype: Filtype,
    ): KonvertertFil =
        when (filtype) {
            Filtype.PDF -> rensPdf(innhold)
            Filtype.PNG, Filtype.JPEG -> bildeTilPdf(innhold, filtype)
        }

    private fun rensPdf(innhold: ByteArray): KonvertertFil {
        val dokument =
            try {
                Loader.loadPDF(innhold)
            } catch (_: InvalidPasswordException) {
                throw VedleggAvvist(Avvisning.KRYPTERT_PDF)
            } catch (_: IOException) {
                throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
            }

        return dokument.use { pdf ->
            if (pdf.isEncrypted) throw VedleggAvvist(Avvisning.KRYPTERT_PDF)
            val antallSider = pdf.numberOfPages
            if (antallSider == 0) throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
            if (antallSider > grenser.maksSider) throw VedleggAvvist(Avvisning.FOR_MANGE_SIDER)

            try {
                fjernAktivtInnhold(pdf)
                KonvertertFil(pdf.tilBytes(), antallSider)
            } catch (_: IOException) {
                throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
            }
        }
    }

    /** Fjerner JavaScript, automatiske handlinger, innebygde filer og XFA-skjema. */
    private fun fjernAktivtInnhold(pdf: PDDocument) {
        val katalog = pdf.documentCatalog
        katalog.cosObject.removeItem(COSName.OPEN_ACTION)
        katalog.cosObject.removeItem(COSName.AA)
        katalog.names?.cosObject?.let {
            it.removeItem(COSName.JAVA_SCRIPT)
            it.removeItem(COSName.EMBEDDED_FILES)
        }
        katalog.acroForm?.cosObject?.removeItem(COSName.XFA)

        pdf.pages.forEach { side ->
            side.cosObject.removeItem(COSName.AA)
            val annotasjoner = side.annotations.filterNot { it is PDAnnotationFileAttachment }
            annotasjoner.forEach {
                it.cosObject.removeItem(COSName.A)
                it.cosObject.removeItem(COSName.AA)
            }
            side.annotations = annotasjoner
        }
    }

    private fun bildeTilPdf(
        innhold: ByteArray,
        filtype: Filtype,
    ): KonvertertFil {
        val orientering = if (filtype == Filtype.JPEG) ExifOrientering.fraJpeg(innhold) else ExifOrientering.NORMAL
        val bilde = tilRgb(lesBilde(innhold, orientering)).medOrientering(orientering)
        return PDDocument().use { pdf ->
            val side = PDPage(PDRectangle.A4)
            pdf.addPage(side)

            val pdfBilde =
                when (filtype) {
                    Filtype.JPEG -> JPEGFactory.createFromImage(pdf, bilde, JPEG_KVALITET)
                    else -> LosslessFactory.createFromImage(pdf, bilde)
                }

            val bredde = side.mediaBox.width - 2 * MARG
            val hoeyde = side.mediaBox.height - 2 * MARG
            val skala = min(1f, min(bredde / bilde.width, hoeyde / bilde.height))
            val w = bilde.width * skala
            val h = bilde.height * skala
            PDPageContentStream(pdf, side).use {
                it.drawImage(pdfBilde, MARG + (bredde - w) / 2, side.mediaBox.height - MARG - h, w, h)
            }
            KonvertertFil(pdf.tilBytes(), antallSider = 1)
        }
    }

    /**
     * Leser bredde og høyde fra headeren før dekoding, så et lite bilde med enorme dimensjoner ikke fyller minnet.
     * Store bilder dekodes med subsampling ned mot A4 i 300 dpi.
     */
    private fun lesBilde(
        innhold: ByteArray,
        orientering: Int,
    ): BufferedImage {
        val input =
            ImageIO.createImageInputStream(ByteArrayInputStream(innhold)) ?: throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
        return input.use {
            val leser =
                ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
            try {
                leser.setInput(input, true, true)
                val bredde = leser.getWidth(0)
                val hoeyde = leser.getHeight(0)
                if (bredde <= 0 || hoeyde <= 0) throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
                if (bredde.toLong() * hoeyde > grenser.maksPiksler) throw VedleggAvvist(Avvisning.FOR_STOR)

                // Grensen gjelder bildet slik det skal stå på siden.
                val (maksBredde, maksHoeyde) =
                    if (ExifOrientering.byttetBreddeOgHoeyde(orientering)) {
                        MAKS_HOEYDE_PX to MAKS_BREDDE_PX
                    } else {
                        MAKS_BREDDE_PX to MAKS_HOEYDE_PX
                    }
                val faktor = max(1, ceil(max(bredde / maksBredde, hoeyde / maksHoeyde)).toInt())
                val parametere =
                    leser.defaultReadParam.apply {
                        if (faktor >
                            1
                        ) {
                            setSourceSubsampling(faktor, faktor, 0, 0)
                        }
                    }
                leser.read(0, parametere)
            } catch (e: VedleggAvvist) {
                throw e
            } catch (_: Exception) {
                throw VedleggAvvist(Avvisning.UGYLDIG_FIL)
            } finally {
                leser.dispose()
            }
        }
    }

    /** Tegner bildet på hvit bakgrunn uten alfakanal. JPEG i PDF tåler ikke gjennomsiktighet. */
    private fun tilRgb(bilde: BufferedImage): BufferedImage {
        if (bilde.type == BufferedImage.TYPE_INT_RGB) return bilde
        return BufferedImage(bilde.width, bilde.height, BufferedImage.TYPE_INT_RGB).also { rgb ->
            val g = rgb.createGraphics()
            try {
                g.color = Color.WHITE
                g.fillRect(0, 0, bilde.width, bilde.height)
                g.drawImage(bilde, 0, 0, null)
            } finally {
                g.dispose()
            }
        }
    }

    private fun PDDocument.tilBytes(): ByteArray = ByteArrayOutputStream().also { save(it) }.toByteArray()

    private companion object {
        const val MARG = 36f
        const val JPEG_KVALITET = 0.85f
        const val MAKS_BREDDE_PX = 2480.0
        const val MAKS_HOEYDE_PX = 3508.0
    }
}