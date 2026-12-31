package spectralssic.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image

/** Color of the player. [ALBUM] takes it from the cover. Same values as the Android app. */
enum class ImmersiveTheme(val label: String, val glow: Color, val base: Color) {
  ALBUM("Álbum", Color(0xFFB98CFF), Color(0xFF1B1030)),
  EMBER("Brasa", Color(0xFFFF8A3D), Color(0xFF7A1E05)),
  OCEAN("Océano", Color(0xFF4FC3F7), Color(0xFF06345C)),
  MINT("Menta", Color(0xFF5EEAC0), Color(0xFF06463A)),
  VIOLET("Violeta", Color(0xFFB388FF), Color(0xFF34106E)),
  CRIMSON("Carmesí", Color(0xFFFF6B7D), Color(0xFF640A1C)),
  GOLD("Dorado", Color(0xFFFFD54F), Color(0xFF5C4204)),
  MONO("Mono", Color(0xFFE6E6E6), Color(0xFF1C1C1C)),
}

/** A light color for accents and a dark one behind. */
data class ImmersiveColors(val accent: Color, val base: Color)

private val DefaultColors = ImmersiveColors(ImmersiveTheme.ALBUM.glow, ImmersiveTheme.ALBUM.base)

@Composable
fun rememberImmersiveColors(theme: ImmersiveTheme, thumbnail: String?): ImmersiveColors {
  val album by
    produceState(DefaultColors, thumbnail) {
      value =
        if (thumbnail == null) DefaultColors
        else
          withContext(Dispatchers.IO) { runCatching { colorsOf(thumbnail.coverSize(96)) } }
            .getOrDefault(DefaultColors)
    }
  return if (theme == ImmersiveTheme.ALBUM) album else ImmersiveColors(theme.glow, theme.base)
}

private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

private fun colorsOf(url: String): ImmersiveColors {
  val bytes =
    http.newCall(Request.Builder().url(url).build()).execute().use {
      if (!it.isSuccessful) return DefaultColors
      it.body.bytes()
    }
  return dominantColors(Bitmap.makeFromImage(Image.makeFromEncoded(bytes)))
}

private const val HUE_BINS = 24
private const val MIN_ACCENT_LUMINANCE = 0.45f

private fun dominantColors(bitmap: Bitmap): ImmersiveColors {
  val weights = FloatArray(HUE_BINS)
  val sums = Array(HUE_BINS) { FloatArray(3) }
  val all = FloatArray(3)
  var count = 0
  val hsb = FloatArray(3)
  val step = (maxOf(bitmap.width, bitmap.height) / 64).coerceAtLeast(1)
  for (y in 0 until bitmap.height step step) {
    for (x in 0 until bitmap.width step step) {
      val argb = bitmap.getColor(x, y)
      val rgb = intArrayOf(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
      for (i in 0..2) all[i] += rgb[i].toFloat()
      count++
      java.awt.Color.RGBtoHSB(rgb[0], rgb[1], rgb[2], hsb)
      if (hsb[1] < 0.25f || hsb[2] < 0.2f) continue
      val weight = hsb[1] * hsb[2]
      val bin = (hsb[0] * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
      weights[bin] += weight
      for (i in 0..2) sums[bin][i] += rgb[i] * weight
    }
  }
  if (count == 0) return DefaultColors
  val average = Color(all[0] / count / 255f, all[1] / count / 255f, all[2] / count / 255f)
  val best = weights.indices.maxBy { weights[it] }
  // Almost grey covers have no hue worth showing.
  val vivid =
    if (weights[best] < count * 0.01f) lerp(average, Color.White, 0.5f)
    else sums[best].let { Color(it[0] / weights[best] / 255f, it[1] / weights[best] / 255f, it[2] / weights[best] / 255f) }
  return ImmersiveColors(
    accent = vivid.readableOnDark(),
    base = lerp(lerp(vivid, average, 0.4f), Color.Black, 0.6f),
  )
}

/** Covers without light colors would give lyrics nobody can read over the dark backdrop. */
private fun Color.readableOnDark(): Color {
  var color = this
  repeat(8) {
    if (color.luminance() >= MIN_ACCENT_LUMINANCE) return color
    color = lerp(color, Color.White, 0.2f)
  }
  return color
}
