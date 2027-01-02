package echo.music.iad1tya.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import echo.music.dsp.core.effects.SoundEffect
import echo.music.dsp.core.effects.SoundStyle
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R

/** Sound effects of the current song, or of any song of a blend. [songId] null: the main one. */
@Composable
fun SoundEffectsSheet(songId: String? = null) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val service = playerConnection.service
  val mix by playerConnection.mixState.collectAsState()
  val mainSong by playerConnection.mediaMetadata.collectAsState()
  val mainSound by service.soundStyle.collectAsState()
  var target by remember { mutableStateOf(songId) }

  val layer = mix.layers.firstOrNull { it.id == target }
  val sound = layer?.sound ?: mainSound
  val change = { new: SoundStyle ->
    if (layer != null) service.mixController.setLayerSound(layer.id, new)
    else service.setSoundStyle(new)
  }

  Column(
    Modifier.fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(
        bottom = 16.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
      ),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      stringResource(R.string.sound_effects),
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
    )
    if (!service.canApplySoundEffects) {
      Text(
        stringResource(R.string.sound_unavailable),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
      )
    }
    if (mix.isActive) {
      Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        mainSong?.let { song -> SongChip(song.title, layer == null) { target = null } }
        mix.layers.forEach { SongChip(it.metadata.title, it.id == layer?.id) { target = it.id } }
      }
    }

    val tile: @Composable (SoundEffect, Modifier) -> Unit = { effect, modifier ->
      EffectTile(effect, effect == sound.effect, modifier) { change(sound.copy(effect = effect)) }
    }
    tile(SoundEffect.NONE, Modifier.fillMaxWidth())
    (SoundEffect.entries - SoundEffect.NONE).chunked(2).forEach { row ->
      Row(
        Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        row.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
      }
    }

    if (sound.effect != SoundEffect.NONE) {
      val label = stringResource(R.string.sound_intensity)
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(
          value = sound.intensity,
          onValueChange = { change(sound.copy(intensity = it)) },
          modifier =
            Modifier.weight(1f).padding(horizontal = 12.dp).semantics {
              contentDescription = label
            },
        )
        Text("${(sound.intensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
      }
    }
  }
}

@Composable
private fun SongChip(title: String, selected: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Text(
    title,
    style = MaterialTheme.typography.labelLarge,
    color = if (selected) colors.surface else colors.onSurface,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier =
      Modifier.clip(CircleShape)
        .background(if (selected) colors.onSurface else colors.surfaceVariant.copy(alpha = 0.3f))
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .widthIn(max = 150.dp),
  )
}

@Composable
private fun EffectTile(
  effect: SoundEffect,
  selected: Boolean,
  modifier: Modifier,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(20.dp)
  val colors = MaterialTheme.colorScheme
  Column(
    modifier
      .clip(shape)
      .background(colors.surfaceVariant.copy(alpha = 0.3f))
      .border(2.dp, if (selected) colors.onSurface else Color.Transparent, shape)
      .selectable(selected, role = Role.RadioButton, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 12.dp)
  ) {
    Text(
      stringResource(effect.title),
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
    )
    Text(
      stringResource(effect.description),
      style = MaterialTheme.typography.bodySmall,
      color = colors.onSurfaceVariant,
    )
  }
}

private val SoundEffect.title: Int
  get() =
    when (this) {
      SoundEffect.NONE -> R.string.sound_none
      SoundEffect.UNDERWATER -> R.string.sound_underwater
      SoundEffect.NEXT_ROOM -> R.string.sound_next_room
      SoundEffect.CONCERT -> R.string.sound_concert
      SoundEffect.AROUND -> R.string.sound_around
      SoundEffect.RADIO -> R.string.sound_radio
      SoundEffect.VINYL -> R.string.sound_vinyl
    }

private val SoundEffect.description: Int
  get() =
    when (this) {
      SoundEffect.NONE -> R.string.sound_none_desc
      SoundEffect.UNDERWATER -> R.string.sound_underwater_desc
      SoundEffect.NEXT_ROOM -> R.string.sound_next_room_desc
      SoundEffect.CONCERT -> R.string.sound_concert_desc
      SoundEffect.AROUND -> R.string.sound_around_desc
      SoundEffect.RADIO -> R.string.sound_radio_desc
      SoundEffect.VINYL -> R.string.sound_vinyl_desc
    }
