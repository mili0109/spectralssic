package echo.music.iad1tya.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.CustomBgModeKey
import echo.music.iad1tya.constants.ImmersiveBackdropKey
import echo.music.iad1tya.constants.ImmersiveClockKey
import echo.music.iad1tya.constants.ImmersiveDimOthersKey
import echo.music.iad1tya.constants.ImmersiveLyricsFocusKey
import echo.music.iad1tya.constants.ImmersivePlayerKey
import echo.music.iad1tya.constants.ImmersiveThemeKey
import echo.music.iad1tya.ui.component.CustomBgMode
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Color of the carousel player. [ALBUM] takes it from the cover. */
enum class ImmersiveTheme(@StringRes val label: Int, val glow: Color, val base: Color) {
  ALBUM(R.string.immersive_theme_album, Color(0xFFB98CFF), Color(0xFF1B1030)),
  EMBER(R.string.immersive_theme_ember, Color(0xFFFF8A3D), Color(0xFF7A1E05)),
  OCEAN(R.string.immersive_theme_ocean, Color(0xFF4FC3F7), Color(0xFF06345C)),
  MINT(R.string.immersive_theme_mint, Color(0xFF5EEAC0), Color(0xFF06463A)),
  VIOLET(R.string.immersive_theme_violet, Color(0xFFB388FF), Color(0xFF34106E)),
  CRIMSON(R.string.immersive_theme_crimson, Color(0xFFFF6B7D), Color(0xFF640A1C)),
  GOLD(R.string.immersive_theme_gold, Color(0xFFFFD54F), Color(0xFF5C4204)),
  MONO(R.string.immersive_theme_mono, Color(0xFFE6E6E6), Color(0xFF1C1C1C)),
}

/** The two colors the player is painted with: a light one for accents and a dark one behind. */
data class ImmersiveColors(val accent: Color, val base: Color)

private const val MIN_ACCENT_LUMINANCE = 0.45f

@Composable
fun rememberImmersiveColors(thumbnailUrl: String?): ImmersiveColors {
  val context = LocalContext.current
  val theme by rememberEnumPreference(ImmersiveThemeKey, ImmersiveTheme.ALBUM)
  val default = ImmersiveColors(ImmersiveTheme.ALBUM.glow, ImmersiveTheme.ALBUM.base)
  val album by
    produceState(initialValue = default, thumbnailUrl) {
      if (thumbnailUrl == null) {
        value = default
        return@produceState
      }
      value =
        withContext(Dispatchers.IO) {
          val request =
            ImageRequest.Builder(context)
              .data(thumbnailUrl)
              .size(100, 100)
              .allowHardware(false)
              .build()
          val bitmap =
            runCatching { context.imageLoader.execute(request).image?.toBitmap() }.getOrNull()
              ?: return@withContext default
          val palette = Palette.from(bitmap).maximumColorCount(12).generate()
          val vivid =
            palette.lightVibrantSwatch ?: palette.vibrantSwatch ?: palette.lightMutedSwatch
          val dark = palette.darkVibrantSwatch ?: palette.darkMutedSwatch ?: palette.dominantSwatch
          ImmersiveColors(
            accent = vivid?.let { Color(it.rgb).readableOnDark() } ?: Color.White,
            base = dark?.let { lerp(Color(it.rgb), Color.Black, 0.25f) } ?: default.base,
          )
        }
    }
  return if (theme == ImmersiveTheme.ALBUM) album else ImmersiveColors(theme.glow, theme.base)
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

/** Full-screen background: the cover out of focus, tinted with the chosen color. */
@Composable
fun ImmersiveBackdrop(thumbnailUrl: String?, alphaProvider: () -> Float) {
  val context = LocalContext.current
  val theme by rememberEnumPreference(ImmersiveThemeKey, ImmersiveTheme.ALBUM)
  val showCover by rememberPreference(ImmersiveBackdropKey, true)
  val colors = rememberImmersiveColors(thumbnailUrl)

  Box(Modifier.fillMaxSize().graphicsLayer { alpha = alphaProvider() }) {
    Box(
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(lerp(colors.base, colors.accent, 0.35f), colors.base, Color.Black)
          )
        )
    )
    if (showCover && thumbnailUrl != null) {
      AsyncImage(
        // Tiny on purpose: upscaling it already looks soft where blur is unavailable (Android 11-).
        model =
          ImageRequest.Builder(context)
            .data(thumbnailUrl)
            .size(48, 48)
            .crossfade(600)
            .build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().blur(48.dp),
      )
      if (theme != ImmersiveTheme.ALBUM) {
        Box(Modifier.fillMaxSize().background(colors.base.copy(alpha = 0.7f)))
      }
    }
    Box(
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.35f),
            0.35f to Color.Black.copy(alpha = 0.2f),
            1f to Color.Black.copy(alpha = 0.7f),
          )
        )
    )
  }
}

/**
 * The user's own background (image, color or gradient) stays with the album theme. Any other theme
 * paints the background itself, and a blurred cover is what the backdrop already is.
 */
@Composable
fun immersiveUsesCustomBackground(): Boolean {
  val theme by rememberEnumPreference(ImmersiveThemeKey, ImmersiveTheme.ALBUM)
  val backdrop by rememberPreference(ImmersiveBackdropKey, true)
  val customMode by rememberPreference(CustomBgModeKey, CustomBgMode.OFF.name)
  return theme == ImmersiveTheme.ALBUM &&
    backdrop &&
    CustomBgMode.fromName(customMode) != CustomBgMode.COVER
}

/** Panel with every option of the carousel player. */
@Composable
fun ImmersiveStyleSheet(onDismiss: () -> Unit) {
  var enabled by rememberPreference(ImmersivePlayerKey, true)
  var lyricsFocus by rememberPreference(ImmersiveLyricsFocusKey, false)
  var dimOthers by rememberPreference(ImmersiveDimOthersKey, false)
  var backdrop by rememberPreference(ImmersiveBackdropKey, true)
  var clock by rememberPreference(ImmersiveClockKey, true)
  var theme by rememberEnumPreference(ImmersiveThemeKey, ImmersiveTheme.ALBUM)

  Column(
    Modifier.fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .windowInsetsPadding(WindowInsets.navigationBars)
      .padding(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text(
      stringResource(R.string.immersive_style),
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
    )
    ChoiceRow(
      title = stringResource(R.string.immersive_layout),
      first = stringResource(R.string.immersive_layout_standard),
      second = stringResource(R.string.immersive_layout_lyrics),
      secondSelected = lyricsFocus,
      onSelect = { lyricsFocus = it },
    )
    ChoiceRow(
      title = stringResource(R.string.immersive_other_songs),
      first = stringResource(R.string.immersive_shown),
      second = stringResource(R.string.immersive_dimmed),
      secondSelected = dimOthers,
      onSelect = { dimOthers = it },
    )
    Text(
      stringResource(R.string.immersive_color),
      style = MaterialTheme.typography.titleSmall,
    )
    ImmersiveTheme.entries.chunked(4).forEach { row ->
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { option ->
          ThemeTile(option, selected = option == theme, modifier = Modifier.weight(1f)) {
            theme = option
          }
        }
      }
    }
    SwitchRow(
      stringResource(R.string.immersive_backdrop),
      stringResource(R.string.immersive_backdrop_desc),
      backdrop,
    ) {
      backdrop = it
    }
    SwitchRow(stringResource(R.string.immersive_clock), null, clock) { clock = it }
    TextButton(
      onClick = {
        enabled = false
        onDismiss()
      },
      modifier = Modifier.align(Alignment.CenterHorizontally),
    ) {
      Text(stringResource(R.string.immersive_use_classic))
    }
  }
}

@Composable
private fun ChoiceRow(
  title: String,
  first: String,
  second: String,
  secondSelected: Boolean,
  onSelect: (Boolean) -> Unit,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    Row(
      Modifier.clip(CircleShape)
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        .padding(4.dp)
    ) {
      listOf(first to false, second to true).forEach { (label, value) ->
        val selected = secondSelected == value
        Text(
          text = label,
          style = MaterialTheme.typography.labelLarge,
          color =
            if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier =
            Modifier.clip(CircleShape)
              .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
              .selectable(selected, role = Role.RadioButton) { onSelect(value) }
              .padding(horizontal = 14.dp, vertical = 10.dp),
        )
      }
    }
  }
}

@Composable
private fun ThemeTile(
  theme: ImmersiveTheme,
  selected: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(16.dp)
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        .border(
          width = 2.dp,
          color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
          shape = shape,
        )
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(vertical = 12.dp, horizontal = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    val colors =
      if (theme == ImmersiveTheme.ALBUM) {
        listOf(Color(0xFFFF8A3D), Color(0xFFB388FF), Color(0xFF4FC3F7))
      } else {
        listOf(theme.glow, theme.base)
      }
    Box(Modifier.size(28.dp).clip(CircleShape).background(Brush.linearGradient(colors)))
    Spacer(Modifier.height(6.dp))
    Text(
      stringResource(theme.label),
      style = MaterialTheme.typography.labelMedium,
      textAlign = TextAlign.Center,
      maxLines = 1,
    )
  }
}

@Composable
private fun SwitchRow(
  title: String,
  description: String?,
  checked: Boolean,
  onChange: (Boolean) -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      if (description != null) {
        Text(
          description,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Switch(checked = checked, onCheckedChange = null)
  }
}
