package com.usaginoyami.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import java.io.File
import java.io.IOException

object ImageConverter {

    enum class Format(val label: String, val ext: String) {
        PNG("PNG", "png"), JPG("JPG", "jpg"), WEBP("WEBP", "webp")
    }

    /** Acima disso a imagem é reduzida na leitura, para não estourar a memória (≈160 MB em ARGB_8888). */
    private const val MAX_PIXELS = 40_000_000L

    /** Dados da câmera que vão junto para o JPG convertido. */
    private val COPY_TAGS = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
    )

    /** Converte [src] para [format] na mesma pasta, sem mexer no original. Retorna o novo arquivo. */
    fun convert(src: File, format: Format, quality: Int): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Não consegui ler ${src.name}")

        val exif = runCatching { ExifInterface(src.path) }.getOrNull()
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            ?: ExifInterface.ORIENTATION_NORMAL

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight) }
        val decoded: Bitmap? = try {
            BitmapFactory.decodeFile(src.path, options)
        } catch (e: OutOfMemoryError) {
            null
        }
        var bitmap: Bitmap = decoded ?: throw IOException("Não consegui ler ${src.name} (imagem grande demais?)")

        val target = FileOps.uniqueTarget(
            src.parentFile ?: throw IOException("Pasta inválida"),
            "${src.nameWithoutExtension}.${format.ext}",
        )
        try {
            // Foto de celular guarda a rotação no EXIF: aplica nos pixels para a cópia não sair deitada.
            val oriented = applyOrientation(bitmap, orientation)
            if (oriented !== bitmap) {
                bitmap.recycle()
                bitmap = oriented
            }
            if (format == Format.JPG && bitmap.hasAlpha()) {
                val flat = flattenOnWhite(bitmap)
                bitmap.recycle()
                bitmap = flat
            }
            target.outputStream().use { out ->
                val ok = bitmap.compress(compressFormat(format, quality), quality.coerceIn(1, 100), out)
                if (!ok) throw IOException("Falha ao converter ${src.name}")
            }
            if (format == Format.JPG && exif != null) copyExif(exif, target)
        } catch (e: OutOfMemoryError) {
            target.delete()
            throw IOException("Memória insuficiente para converter ${src.name}")
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            bitmap.recycle()
        }
        return target
    }

    private fun sampleSizeFor(width: Int, height: Int): Int {
        var sample = 1
        while (width.toLong() * height / (sample.toLong() * sample) > MAX_PIXELS) sample *= 2
        return sample
    }

    private fun applyOrientation(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.postRotate(90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.postRotate(-90f)
                m.postScale(-1f, 1f)
            }
            else -> return src
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun copyExif(from: ExifInterface, target: File) {
        runCatching {
            val out = ExifInterface(target.path)
            for (tag in COPY_TAGS) from.getAttribute(tag)?.let { out.setAttribute(tag, it) }
            // A rotação já foi aplicada nos pixels.
            out.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            out.saveAttributes()
        }
    }

    @Suppress("DEPRECATION")
    private fun compressFormat(format: Format, quality: Int): Bitmap.CompressFormat = when (format) {
        Format.PNG -> Bitmap.CompressFormat.PNG
        Format.JPG -> Bitmap.CompressFormat.JPEG
        Format.WEBP ->
            if (Build.VERSION.SDK_INT >= 30) {
                if (quality >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
    }

    private fun flattenOnWhite(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, 0f, 0f, null)
        return out
    }
}
