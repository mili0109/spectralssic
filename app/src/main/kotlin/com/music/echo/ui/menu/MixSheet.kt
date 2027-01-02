package echo.music.iad1tya.ui.menu

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import echo.music.dsp.core.effects.SoundEffect
import echo.music.dsp.core.effects.SoundStyle
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalListenTogetherManager
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.extensions.metadata
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.mix.MAX_MIX_SONGS
import echo.music.iad1tya.playback.mix.MixAddResult
import echo.music.iad1tya.playback.mix.MixLayer
import echo.music.iad1tya.playback.mix.MixLayerStatus
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.utils.makeTimeString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private sealed interface MixSearch {
  data object Idle : MixSearch

  data object Loading : MixSearch

  data class Results(val songs: List<MediaMetadata>, val offline: Boolean) : MixSearch
}

private const val SEARCH_DEBOUNCE_MS = 350L
private const val LIBRARY_RESULTS = 5
private const val QUEUE_SUGGESTIONS = 15

/** "Juntar canción": search songs to play on top of the current one and balance their volumes. */
@Composable
fun MixSheet() {
  val context = LocalContext.current
  val database = LocalDatabase.current
  val focusManager = LocalFocusManager.current
  val playerConnection = LocalPlayerConnection.current ?: return
  val listenTogetherManager = LocalListenTogetherManager.current
  val mixer = playerConnection.service.mixController
  val menuState = LocalMenuState.current
  val mix by playerConnection.mixState.collectAsState()
  val mainSound by playerConnection.service.soundStyle.collectAsState()
  val mainSong by playerConnection.mediaMetadata.collectAsState()
  val queueWindows by playerConnection.queueWindows.collectAsState()

  var query by rememberSaveable { mutableStateOf("") }
  var search by remember { mutableStateOf<MixSearch>(MixSearch.Idle) }

  LaunchedEffect(query) {
    val text = query.trim()
    if (text.isEmpty()) {
      search = MixSearch.Idle
      return@LaunchedEffect
    }
    delay(SEARCH_DEBOUNCE_MS)
    search = MixSearch.Loading
    search =
      withContext(Dispatchers.IO) {
        val library =
          database.searchSongs(text, LIBRARY_RESULTS).first().map { it.toMediaMetadata() }
        val online = YouTube.search(text, YouTube.SearchFilter.FILTER_SONG)
        val found =
          online.getOrNull()?.items.orEmpty().filterIsInstance<SongItem>().map {
            it.toMediaMetadata()
          }
        MixSearch.Results((library + found).distinctBy { it.id }, offline = online.isFailure)
      }
  }

  fun add(song: MediaMetadata) {
    val result =
      if (listenTogetherManager?.isInRoom == true) MixAddResult.LISTEN_TOGETHER
      else playerConnection.service.addToMix(song)
    if (result == MixAddResult.ADDED) {
      query = ""
      focusManager.clearFocus()
    } else {
      Toast.makeText(context, result.message(), Toast.LENGTH_SHORT).show()
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxWidth().imePadding(),
    contentPadding =
      PaddingValues(
        bottom = 16.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
      ),
  ) {
    item(key = "header") {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.mix_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text =
              if (mix.isActive) stringResource(R.string.mix_count, mix.songCount, MAX_MIX_SONGS)
              else stringResource(R.string.mix_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (mix.isActive) {
          TextButton(onClick = mixer::clear) { Text(stringResource(R.string.mix_clear)) }
        }
      }
      Spacer(Modifier.height(16.dp))
    }

    mainSong?.let { song ->
      item(key = "main") {
        MixCard {
          SongRow(song, stringResource(R.string.mix_main_song)) {
            EffectButton(song.title, mainSound) { menuState.show { SoundEffectsSheet() } }
          }
          if (mix.isActive) {
            VolumeSlider(song.title, mix.mainVolume, mixer::setMainVolume)
          }
        }
      }
    }

    items(mix.layers, key = { "layer_${it.id}" }) { layer ->
      MixCard {
        SongRow(
          song = layer.metadata,
          subtitle =
            when (layer.status) {
              MixLayerStatus.FAILED -> stringResource(R.string.mix_song_failed)
              MixLayerStatus.ENDED -> stringResource(R.string.mix_song_ended)
              else -> layer.metadata.artists.joinToString { it.name }
            },
        ) {
          if (layer.status == MixLayerStatus.LOADING) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
          }
          EffectButton(layer.metadata.title, layer.sound) {
            menuState.show { SoundEffectsSheet(layer.id) }
          }
          IconButton(onClick = { mixer.remove(layer.id) }) {
            Icon(
              painterResource(R.drawable.close),
              contentDescription = stringResource(R.string.mix_remove, layer.metadata.title),
            )
          }
        }
        VolumeSlider(layer.metadata.title, layer.volume) { mixer.setLayerVolume(layer.id, it) }
        PositionSlider(layer) { mixer.seekLayer(layer.id, it) }
      }
    }

    if (mix.canAddMore) {
      item(key = "search") {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
          placeholder = { Text(stringResource(R.string.mix_search)) },
          leadingIcon = { Icon(painterResource(R.drawable.search), contentDescription = null) },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
        )
      }

      when (val current = search) {
        MixSearch.Idle -> {
          val used = mix.layers.map { it.id } + mainSong?.id
          val suggestions =
            queueWindows
              .mapNotNull { it.mediaItem.metadata }
              .distinctBy { it.id }
              .filter { it.id !in used }
              .take(QUEUE_SUGGESTIONS)
          if (suggestions.isNotEmpty()) {
            item(key = "queue_title") {
              Text(
                text = stringResource(R.string.mix_from_queue),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
              )
            }
            items(suggestions, key = { "queue_${it.id}" }) { AddableSong(it) { add(it) } }
          }
        }
        MixSearch.Loading ->
          item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
              CircularProgressIndicator()
            }
          }
        is MixSearch.Results -> {
          if (current.songs.isEmpty() || current.offline) {
            item(key = "message") {
              Text(
                text =
                  stringResource(
                    if (current.offline) R.string.mix_search_failed else R.string.mix_no_results
                  ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
              )
            }
          }
          items(current.songs, key = { "result_${it.id}" }) { AddableSong(it) { add(it) } }
        }
      }
    }
  }
}

private fun MixAddResult.message(): Int =
  when (this) {
    MixAddResult.ADDED -> R.string.mix_title
    MixAddResult.NOTHING_PLAYING -> R.string.mix_nothing_playing
    MixAddResult.FULL -> R.string.mix_full
    MixAddResult.ALREADY_IN_MIX -> R.string.mix_already
    MixAddResult.CASTING -> R.string.mix_casting
    MixAddResult.LISTEN_TOGETHER -> R.string.mix_listen_together
    MixAddResult.BIT_PERFECT -> R.string.mix_bit_perfect
    MixAddResult.CROSSFADING -> R.string.mix_crossfading
  }

@Composable
private fun MixCard(content: @Composable () -> Unit) {
  Column(
    Modifier.fillMaxWidth()
      .padding(bottom = 8.dp)
      .clip(RoundedCornerShape(24.dp))
      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
      .padding(12.dp)
  ) {
    content()
  }
}

@Composable
private fun SongRow(
  song: MediaMetadata,
  subtitle: String,
  modifier: Modifier = Modifier,
  trailing: @Composable () -> Unit = {},
) {
  Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    AsyncImage(
      model = song.thumbnailUrl,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier =
        Modifier.size(48.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant),
    )
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
      Text(
        text = song.title,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    trailing()
  }
}

@Composable
private fun AddableSong(song: MediaMetadata, onAdd: () -> Unit) {
  SongRow(
    song = song,
    subtitle = song.artists.joinToString { it.name },
    modifier =
      Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onAdd).padding(vertical = 6.dp),
  ) {
    Box(
      modifier =
        Modifier.padding(horizontal = 8.dp)
          .size(32.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.primary),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painterResource(R.drawable.add),
        contentDescription = stringResource(R.string.mix_add_song),
        tint = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun VolumeSlider(title: String, volume: Float, onChange: (Float) -> Unit) {
  val label = stringResource(R.string.mix_volume_of, title)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(
      painterResource(if (volume == 0f) R.drawable.volume_off else R.drawable.volume_up),
      contentDescription = null,
      modifier = Modifier.size(20.dp),
    )
    Slider(
      value = volume,
      onValueChange = onChange,
      modifier =
        Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = label },
    )
    Text("${(volume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
  }
}

@Composable
private fun EffectButton(title: String, sound: SoundStyle, onClick: () -> Unit) {
  IconButton(onClick = onClick) {
    Icon(
      painterResource(R.drawable.tune),
      contentDescription = stringResource(R.string.sound_effect_of, title),
      tint =
        if (sound.effect == SoundEffect.NONE) MaterialTheme.colorScheme.onSurfaceVariant
        else MaterialTheme.colorScheme.primary,
    )
  }
}

/** Lets the user line up an added song with the main one. */
@Composable
private fun PositionSlider(layer: MixLayer, onSeek: (Long) -> Unit) {
  if (layer.durationMs <= 0L || layer.status == MixLayerStatus.FAILED) return
  val label = stringResource(R.string.mix_position_of, layer.metadata.title)
  var dragging by remember { mutableStateOf(false) }
  var dragValue by remember { mutableFloatStateOf(0f) }
  val position = if (dragging) dragValue else layer.positionMs.toFloat()

  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(makeTimeString(position.toLong()), style = MaterialTheme.typography.labelMedium)
    Slider(
      value = position.coerceIn(0f, layer.durationMs.toFloat()),
      valueRange = 0f..layer.durationMs.toFloat(),
      onValueChange = {
        dragging = true
        dragValue = it
      },
      onValueChangeFinished = {
        onSeek(dragValue.toLong())
        dragging = false
      },
      modifier =
        Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = label },
    )
    Text(makeTimeString(layer.durationMs), style = MaterialTheme.typography.labelMedium)
  }
}
