package com.usaginoyami.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import java.io.File
import java.io.IOException

object ImageConverter {

    enum class Format(val label: String, val ext: String) {
        PNG("PNG", "png"), JPG("JPG", "jpg"), WEBP("WEBP", "webp")
    }

    /** Converte [src] para [format] na mesma pasta, sem mexer no original. Retorna o novo arquivo. */
    fun convert(src: File, format: Format, quality: Int): File {
        val original = BitmapFactory.decodeFile(src.path) ?: throw IOException("Não consegui ler ${src.name}")
        val bitmap = if (format == Format.JPG && original.hasAlpha()) flattenOnWhite(original) else original
        val target = FileOps.uniqueTarget(src.parentFile ?: throw IOException("Pasta inválida"), "${src.nameWithoutExtension}.${format.ext}")
        try {
            target.outputStream().use { out ->
                val ok = bitmap.compress(compressFormat(format, quality), quality.coerceIn(1, 100), out)
                if (!ok) throw IOException("Falha ao converter ${src.name}")
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            if (bitmap !== original) bitmap.recycle()
            original.recycle()
        }
        return target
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
