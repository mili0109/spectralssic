package spectralssic.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

val GlassFill = Color.White.copy(alpha = 0.12f)
val GlassBorder = Color.White.copy(alpha = 0.24f)
private val BadgeColor = Color(0xFF7C4DFF)
val Faded = Color.White.copy(alpha = 0.7f)

@Composable
fun GlassButton(
  icon: DrawableResource,
  description: String,
  selected: Boolean = false,
  badge: String? = null,
  onClick: () -> Unit,
) {
  Box {
    IconButton(
      onClick = onClick,
      modifier =
        Modifier.size(44.dp)
          .clip(CircleShape)
          .background(if (selected) Color.White else GlassFill)
          .border(1.dp, GlassBorder, CircleShape),
    ) {
      Icon(
        painterResource(icon),
        description,
        tint = if (selected) Color.Black else Color.White,
        modifier = Modifier.size(20.dp),
      )
    }
    if (badge != null) {
      Box(
        Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(BadgeColor),
        contentAlignment = Alignment.Center,
      ) {
        Text(badge, color = Color.White, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
fun PlainIconButton(
  icon: DrawableResource,
  description: String,
  tint: Color = Color.White,
  size: Dp = 24.dp,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(size + 16.dp)) {
    Icon(
      painterResource(icon),
      description,
      tint = if (enabled) tint else tint.copy(alpha = 0.3f),
      modifier = Modifier.size(size),
    )
  }
}

@Composable
fun SongRow(
  song: Song,
  highlighted: Boolean = false,
  onClick: (() -> Unit)? = null,
  trailing: @Composable RowScope.() -> Unit = {},
) {
  val shape = RoundedCornerShape(14.dp)
  Row(
    Modifier.fillMaxWidth()
      .clip(shape)
      .background(if (highlighted) GlassFill else Color.Transparent)
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AsyncImage(
      model = song.thumbnail?.coverSize(120),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(GlassFill),
    )
    Spacer(Modifier.width(12.dp))
    SongText(song, Modifier.weight(1f))
    trailing()
  }
}

@Composable
fun SongText(song: Song, modifier: Modifier = Modifier) {
  Column(modifier) {
    Text(
      song.title,
      color = Color.White,
      fontSize = 14.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      song.artist,
      color = Faded,
      fontSize = 12.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * Slim slider. With [live] every movement is reported, which suits a volume; without it only the
 * release is, which suits a position.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlimSlider(
  value: Float,
  max: Float,
  accent: Color,
  live: Boolean,
  onChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
  onDrag: (Float?) -> Unit = {},
) {
  var dragging by remember { mutableStateOf(false) }
  var dragValue by remember { mutableFloatStateOf(0f) }
  val top = max.coerceAtLeast(0.001f)
  val colors =
    SliderDefaults.colors(
      activeTrackColor = accent,
      inactiveTrackColor = Color.White.copy(alpha = 0.22f),
    )
  Slider(
    value = (if (dragging) dragValue else value).coerceIn(0f, top),
    valueRange = 0f..top,
    onValueChange = {
      dragging = true
      dragValue = it
      onDrag(it)
      if (live) onChange(it)
    },
    onValueChangeFinished = {
      if (!live) onChange(dragValue)
      dragging = false
      onDrag(null)
    },
    thumb = { Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White)) },
    track = {
      SliderDefaults.Track(
        sliderState = it,
        modifier = Modifier.height(4.dp),
        colors = colors,
        drawStopIndicator = null,
        thumbTrackGapSize = 0.dp,
      )
    },
    modifier = modifier.height(28.dp),
  )
}

@Composable
fun PositionSlider(
  positionMs: Long,
  durationMs: Long,
  accent: Color,
  onSeek: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  var preview by remember { mutableStateOf<Float?>(null) }
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Text(formatTime(preview?.toLong() ?: positionMs), color = Faded, fontSize = 12.sp)
    SlimSlider(
      value = positionMs.toFloat(),
      max = durationMs.toFloat(),
      accent = accent,
      live = false,
      onChange = { onSeek(it.toLong()) },
      onDrag = { preview = it },
      modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
    )
    Text(formatTime(durationMs), color = Faded, fontSize = 12.sp)
  }
}
