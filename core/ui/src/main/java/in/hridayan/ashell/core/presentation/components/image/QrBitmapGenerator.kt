package `in`.hridayan.ashell.core.presentation.components.image

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import io.nayuki.qrcodegen.QrCode

private const val DEFAULT_QR_BORDER_MODULES = 2
private const val DEFAULT_QR_PIXELS = 512

/** Generates an inverted high-contrast QR bitmap suitable for expressive tonal containers. */
object QrBitmapGenerator {

    fun generate(
        content: String,
        sizePx: Int = DEFAULT_QR_PIXELS,
        darkColor: Int = Color.BLACK,
        lightColor: Int = Color.WHITE
    ): Bitmap {
        val qr = QrCode.encodeText(content, QrCode.Ecc.MEDIUM)
        val matrixSize = qr.size + DEFAULT_QR_BORDER_MODULES * 2
        val scale = maxOf(1, sizePx / matrixSize)
        val bitmapSize = matrixSize * scale
        val bitmap = createBitmap(bitmapSize, bitmapSize, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(lightColor)

        for (y in 0 until qr.size) {
            for (x in 0 until qr.size) {
                val pixelColor = if (qr.getModule(x, y)) darkColor else lightColor
                fillModule(bitmap, x, y, scale, pixelColor)
            }
        }
        return bitmap
    }

    private fun fillModule(
        bitmap: Bitmap,
        moduleX: Int,
        moduleY: Int,
        scale: Int,
        pixelColor: Int
    ) {
        val startX = (moduleX + DEFAULT_QR_BORDER_MODULES) * scale
        val startY = (moduleY + DEFAULT_QR_BORDER_MODULES) * scale
        for (dy in 0 until scale) {
            for (dx in 0 until scale) {
                bitmap[startX + dx, startY + dy] = pixelColor
            }
        }
    }
}
