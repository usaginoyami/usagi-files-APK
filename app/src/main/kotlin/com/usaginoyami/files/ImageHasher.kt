package com.usaginoyami.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File

/** Impressão digital de 64 bits de uma imagem (dHash): fotos parecidas têm hashes com poucos bits diferentes. */
object ImageHasher {

    fun dHash(file: File): Long? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            // Lê já reduzida (não precisa de detalhe nenhum para 9×8 pixels).
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 64 && bounds.outHeight / (sample * 2) >= 64) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeFile(file.path, options) ?: return null

            val small = Bitmap.createScaledBitmap(decoded, 9, 8, true)
            if (small !== decoded) decoded.recycle()

            var hash = 0L
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val left = gray(small.getPixel(x, y))
                    val right = gray(small.getPixel(x + 1, y))
                    hash = (hash shl 1) or (if (left > right) 1L else 0L)
                }
            }
            small.recycle()
            hash
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    private fun gray(pixel: Int): Int =
        (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
}
