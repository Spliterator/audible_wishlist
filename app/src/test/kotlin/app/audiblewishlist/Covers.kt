package app.audiblewishlist

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult

private val PAPER = listOf(0xFF27566B, 0xFF7A3B3B, 0xFF4B3F72, 0xFF2F5D50, 0xFF8A5A2B, 0xFF37474F, 0xFF6B2D5C, 0xFF9C7A3C, 0xFF3D5A80)
private val INK = listOf(0xFFF2D492, 0xFFF5E6D3, 0xFFF29E4C, 0xFFD8E2DC)

/** Draws a made-up cover for each address, so tests and README pictures need neither the internet nor anyone's artwork. */
@OptIn(DelicateCoilApi::class)
fun drawCovers(context: Context) = SingletonImageLoader.setUnsafe(
    ImageLoader.Builder(context).components {
        add(Interceptor { chain ->
            val number = chain.request.data.toString().filter(Char::isDigit).toIntOrNull() ?: 0
            SuccessResult(cover(number).asImage(), chain.request, DataSource.MEMORY)
        })
    }.build(),
)

private fun cover(number: Int): Bitmap {
    val picture = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    canvas.drawColor(PAPER[number % PAPER.size].toInt())
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK[number % INK.size].toInt(); strokeWidth = 14f }
    when (number % 3) {
        0 -> { canvas.drawCircle(150f, 120f, 62f, ink); canvas.drawLine(50f, 225f, 250f, 225f, ink) }
        1 -> for (i in 0..4) canvas.drawLine(60f + i * 45, 240f - i * 38, 60f + i * 45, 250f, ink)
        else -> { canvas.drawRect(75f, 70f, 225f, 84f, ink); canvas.save(); canvas.rotate(45f, 150f, 175f); canvas.drawRect(105f, 130f, 195f, 220f, ink); canvas.restore() }
    }
    return picture
}
