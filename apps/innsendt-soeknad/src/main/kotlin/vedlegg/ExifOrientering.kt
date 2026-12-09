package no.nav.etterlatte.vedlegg

import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage

/**
 * EXIF-orienteringen sier hvordan kameraet holdt telefonen. Pikslene i fila står alltid på samme måte, så et bilde
 * tatt på høykant blir liggende hvis vi ikke roterer det. Vi leser bare denne ene verdien. Resten av EXIF
 * (GPS-posisjon og annet) blir aldri med, fordi PDF-en lages fra de dekodede pikslene.
 */
internal object ExifOrientering {
    const val NORMAL = 1

    private val EXIF_HEADER = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
    private const val ORIENTERING_TAG = 0x0112
    private const val TYPE_SHORT = 3

    /** Orienteringen (1–8) fra APP1-segmentet i et JPEG. [NORMAL] når den mangler eller ikke kan leses. */
    fun fraJpeg(innhold: ByteArray): Int =
        runCatching { finnOrientering(innhold) }.getOrNull()?.takeIf { it in 1..8 } ?: NORMAL

    /** Orientering 5–8 er rotert 90 grader, så bredde og høyde bytter plass. */
    fun byttetBreddeOgHoeyde(orientering: Int) = orientering in 5..8

    /** Snur og roterer et RGB-bilde slik at det står riktig vei. Bare hele 90 grader, så ingen piksler endres. */
    fun BufferedImage.medOrientering(orientering: Int): BufferedImage {
        if (orientering !in 2..8) return this
        val w = width.toDouble()
        val h = height.toDouble()
        // Matrisene i AffineTransform-rekkefølge (m00, m10, m01, m11, m02, m12): x' = m00·x + m01·y + m02.
        val transform =
            when (orientering) {
                2 -> AffineTransform(-1.0, 0.0, 0.0, 1.0, w, 0.0)
                3 -> AffineTransform(-1.0, 0.0, 0.0, -1.0, w, h)
                4 -> AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, h)
                5 -> AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0)
                6 -> AffineTransform(0.0, 1.0, -1.0, 0.0, h, 0.0)
                7 -> AffineTransform(0.0, -1.0, -1.0, 0.0, h, w)
                else -> AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, w)
            }
        val byttet = byttetBreddeOgHoeyde(orientering)
        return BufferedImage(
            if (byttet) height else width,
            if (byttet) width else height,
            BufferedImage.TYPE_INT_RGB,
        ).also { ut ->
            val g = ut.createGraphics()
            try {
                g.drawImage(this, transform, null)
            } finally {
                g.dispose()
            }
        }
    }

    private fun finnOrientering(b: ByteArray): Int? {
        if (b.size < 4 || b.u8(0) != 0xFF || b.u8(1) != 0xD8) return null
        var pos = 2
        while (pos + 4 <= b.size) {
            if (b.u8(pos) != 0xFF) return null
            val marker = b.u8(pos + 1)
            when {
                marker == 0xFF -> {
                    pos++
                }

                // Bildedata eller slutt på fila: metadata kommer aldri etter dette.
                marker == 0xDA || marker == 0xD9 -> {
                    return null
                }

                marker == 0x01 || marker in 0xD0..0xD7 -> {
                    pos += 2
                }

                else -> {
                    val lengde = (b.u8(pos + 2) shl 8) or b.u8(pos + 3)
                    val slutt = pos + 2 + lengde
                    if (lengde < 2 || slutt > b.size) return null
                    val start = pos + 4
                    if (marker == 0xE1 && b.starterMed(EXIF_HEADER, start, slutt)) {
                        return orienteringFraTiff(b, start + EXIF_HEADER.size, slutt)
                    }
                    pos = slutt
                }
            }
        }
        return null
    }

    private fun orienteringFraTiff(
        b: ByteArray,
        tiff: Int,
        slutt: Int,
    ): Int? {
        val tiffData = Tiff(b, tiff, slutt, littleEndian = b.u8(tiff) == 0x49 && b.u8(tiff + 1) == 0x49)
        if (!tiffData.littleEndian && !(b.u8(tiff) == 0x4D && b.u8(tiff + 1) == 0x4D)) return null
        if (tiffData.u16(2) != 42) return null
        val ifd = tiffData.u32(4)
        val antall = tiffData.u16(ifd)
        for (i in 0 until antall) {
            val felt = ifd + 2 + i * 12
            if (tiffData.u16(felt) == ORIENTERING_TAG) {
                return if (tiffData.u16(felt + 2) == TYPE_SHORT) tiffData.u16(felt + 8) else null
            }
        }
        return null
    }

    /** Leser tall relativt til starten av TIFF-headeren, og aldri utenfor segmentet. */
    private class Tiff(
        private val b: ByteArray,
        private val start: Int,
        private val slutt: Int,
        val littleEndian: Boolean,
    ) {
        fun u16(offset: Int): Int {
            val p = posisjon(offset, 2)
            return if (littleEndian) b.u8(p) or (b.u8(p + 1) shl 8) else (b.u8(p) shl 8) or b.u8(p + 1)
        }

        fun u32(offset: Int): Int {
            val p = posisjon(offset, 4)
            val verdi =
                if (littleEndian) {
                    b.u8(p).toLong() or (b.u8(p + 1).toLong() shl 8) or (b.u8(p + 2).toLong() shl 16) or
                        (b.u8(p + 3).toLong() shl 24)
                } else {
                    (b.u8(p).toLong() shl 24) or (b.u8(p + 1).toLong() shl 16) or (b.u8(p + 2).toLong() shl 8) or
                        b.u8(p + 3).toLong()
                }
            require(verdi <= slutt - start) { "Offset utenfor segmentet" }
            return verdi.toInt()
        }

        private fun posisjon(
            offset: Int,
            lengde: Int,
        ): Int {
            require(offset >= 0 && start + offset + lengde <= slutt) { "Utenfor segmentet" }
            return start + offset
        }
    }

    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF

    private fun ByteArray.starterMed(
        prefiks: ByteArray,
        fra: Int,
        til: Int,
    ) = fra + prefiks.size <= til && prefiks.indices.all { this[fra + it] == prefiks[it] }
}