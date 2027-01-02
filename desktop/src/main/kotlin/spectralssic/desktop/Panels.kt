package spectralssic.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.dsp.core.effects.SoundEffect
import echo.music.dsp.core.effects.SoundStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import spectralssic.desktop.resources.Res
import spectralssic.desktop.resources.add
import spectralssic.desktop.resources.close
import spectralssic.desktop.resources.graphic_eq
import spectralssic.desktop.resources.queue_music
import spectralssic.desktop.resources.search
import spectralssic.desktop.resources.tune
import spectralssic.desktop.resources.volume_up

enum class Panel {
  SEARCH,
  QUEUE,
  LIKED,
  MIX,
  EFFECTS,
  STYLE
}

@Composable
fun PanelFrame(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val shape = RoundedCornerShape(28.dp)
  Column(
    Modifier.width(370.dp)
      .fillMaxHeight()
      .clip(shape)
      .background(Color.Black.copy(alpha = 0.5f))
      .border(1.dp, GlassBorder, shape)
      .padding(16.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        title,
        color = Color.White,
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.weight(1f),
      )
      PlainIconButton(Res.drawable.close, "Cerrar panel", size = 20.dp, onClick = onClose)
    }
    Spacer(Modifier.height(8.dp))
    content()
  }
}

@Composable
fun SearchField(
  value: String,
  hint: String,
  onChange: (String) -> Unit,
  onFocus: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  onSubmit: () -> Unit = {},
) {
  BasicTextField(
    value = value,
    onValueChange = onChange,
    singleLine = true,
    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
    cursorBrush = SolidColor(Color.White),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
    modifier = modifier.onFocusChanged { onFocus(it.isFocused) },
    decorationBox = { field ->
      Row(
        Modifier.clip(CircleShape)
          .background(GlassFill)
          .border(1.dp, GlassBorder, CircleShape)
          .height(44.dp)
          .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(painterResource(Res.drawable.search), null, Modifier.size(18.dp), tint = Faded)
        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          if (value.isEmpty()) Text(hint, color = Faded, fontSize = 15.sp, maxLines = 1)
          field()
        }
        if (value.isNotEmpty()) {
          Icon(
            painterResource(Res.drawable.close),
            "Borrar búsqueda",
            Modifier.size(18.dp).clickable { onChange("") },
            tint = Faded,
          )
        }
      }
    },
  )
}

sealed interface SearchState {
  data object Idle : SearchState

  data object Loading : SearchState

  data class Found(val songs: List<Song>) : SearchState

  data object Failed : SearchState
}

/** Searches while the user types, once they stop for a moment. */
@Composable
fun rememberSearch(query: String): SearchState {
  val state by
    produceState<SearchState>(SearchState.Idle, query) {
      val text = query.trim()
      if (text.length < 2) {
        value = SearchState.Idle
        return@produceState
      }
      delay(400)
      value = SearchState.Loading
      value =
        try {
          SearchState.Found(MusicRepository.search(text))
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          System.err.println("[search] ${e.javaClass.simpleName}: ${e.message}")
          SearchState.Failed
        }
    }
  return state
}

@Composable
fun SearchResults(state: SearchState, songRow: @Composable (Song) -> Unit) {
  when (state) {
    SearchState.Idle -> Hint("Escribe el nombre de una canción o artista.")
    SearchState.Loading ->
      Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 3.dp)
      }
    SearchState.Failed -> Hint("No se pudo buscar. Revisa tu conexión e inténtalo otra vez.")
    is SearchState.Found ->
      if (state.songs.isEmpty()) Hint("No encontré canciones con ese nombre.")
      else LazyColumn { items(state.songs, key = { it.id }) { songRow(it) } }
  }
}

@Composable
private fun Hint(text: String) {
  Text(text, color = Faded, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
}

@Composable
fun SearchPanel(engine: PlayerEngine, state: SearchState, onClose: () -> Unit) {
  val focus = LocalFocusManager.current
  PanelFrame("Resultados", onClose) {
    SearchResults(state) { song ->
      SongRow(
        song,
        highlighted = song.id == engine.current?.id,
        onClick = {
          focus.clearFocus()
          engine.playWithRadio(song)
        },
      ) {
        if (engine.current != null) {
          PlainIconButton(Res.drawable.queue_music, "Poner después", Faded, 18.dp) {
            engine.addToQueue(song)
          }
          PlainIconButton(
            Res.drawable.graphic_eq,
            "Juntar con la que suena",
            Color.White,
            18.dp,
            engine.canAddToMix,
          ) {
            engine.addToMix(song)
          }
        }
      }
    }
  }
}

@Composable
fun QueuePanel(engine: PlayerEngine, onClose: () -> Unit) {
  PanelFrame("Cola", onClose) {
    if (engine.queue.isEmpty()) Hint("La cola está vacía.")
    val list = rememberLazyListState(engine.index.coerceAtLeast(0))
    LaunchedEffect(engine.index) { if (engine.index >= 0) list.animateScrollToItem(engine.index) }
    LazyColumn(state = list) {
      itemsIndexed(engine.queue, key = { _, song -> song.id }) { position, song ->
        SongRow(song, position == engine.index, { engine.playAt(position) }) {
          if (position != engine.index) {
            PlainIconButton(Res.drawable.close, "Quitar de la cola", Faded, 16.dp) {
              engine.removeFromQueue(position)
            }
          }
        }
      }
    }
  }
}

@Composable
fun LikedPanel(engine: PlayerEngine, settings: AppSettings, accent: Color, onClose: () -> Unit) {
  val songs = settings.data.liked
  PanelFrame("Me gusta", onClose) {
    if (songs.isEmpty()) {
      Hint("Pulsa el corazón de una canción para guardarla aquí.")
      return@PanelFrame
    }
    Row {
      TextButton(onClick = { engine.playList(songs) }) { Text("Reproducir", color = accent) }
      TextButton(onClick = { engine.playList(songs.shuffled()) }) { Text("Aleatorio", color = accent) }
    }
    LazyColumn {
      itemsIndexed(songs, key = { _, song -> song.id }) { position, song ->
        SongRow(song, song.id == engine.current?.id, { engine.playList(songs, position) }) {
          PlainIconButton(Res.drawable.queue_music, "Poner después", Faded, 18.dp) {
            engine.addToQueue(song)
          }
          PlainIconButton(Res.drawable.close, "Quitar de Me gusta", Faded, 16.dp) {
            settings.toggleLiked(song)
          }
        }
      }
    }
  }
}

/** Up to three songs at once: volumes and positions above, songs to add below. */
@Composable
fun MixPanel(
  engine: PlayerEngine,
  accent: Color,
  onTyping: (Boolean) -> Unit,
  onEffects: (String?) -> Unit,
  onClose: () -> Unit,
) {
  val main = engine.current
  PanelFrame("Juntar canciones", onClose) {
    if (main == null) {
      Hint("Pon primero una canción y luego añade otras encima.")
      return@PanelFrame
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        if (engine.layers.isEmpty()) "Hasta $MAX_MIX_SONGS a la vez. La cola sigue cuando termina la más larga."
        else "${engine.layers.size + 1} de $MAX_MIX_SONGS canciones",
        color = Faded,
        fontSize = 13.sp,
        modifier = Modifier.weight(1f),
      )
      if (engine.layers.isNotEmpty()) {
        TextButton(onClick = engine::clearMix) { Text("Separar todo", color = accent) }
      }
    }
    Spacer(Modifier.height(8.dp))
    MixCard(
      main,
      engine.mainVolume,
      engine.mainSound,
      accent,
      engine::changeMainVolume,
      onEffects = { onEffects(null) },
    )
    engine.layers.forEach { layer ->
      Spacer(Modifier.height(8.dp))
      MixCard(
        layer.song,
        layer.volume,
        layer.sound,
        accent,
        onVolume = { engine.changeLayerVolume(layer.song.id, it) },
        onEffects = { onEffects(layer.song.id) },
        onRemove = { engine.removeFromMix(layer.song.id) },
      ) {
        when (layer.status) {
          TrackStatus.LOADING -> Hint("Cargando…")
          TrackStatus.FAILED -> Hint("No se pudo reproducir.")
          else ->
            PositionSlider(
              layer.positionMs,
              layer.durationMs,
              accent,
              { engine.seekLayer(layer.song.id, it) },
              Modifier.fillMaxWidth(),
            )
        }
      }
    }
    Spacer(Modifier.height(14.dp))
    if (!engine.canAddToMix) {
      Hint("Quita una canción para añadir otra.")
      return@PanelFrame
    }
    var query by remember { mutableStateOf("") }
    SearchField(query, "Busca una canción para juntar", { query = it }, onTyping, Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    val used = engine.layers.mapTo(HashSet()) { it.song.id } + main.id
    val row: @Composable (Song) -> Unit = { song ->
      SongRow(song, onClick = { engine.addToMix(song) }.takeIf { song.id !in used }) {
        PlainIconButton(
          Res.drawable.add,
          "Juntar ${song.title}",
          size = 20.dp,
          enabled = song.id !in used,
        ) {
          engine.addToMix(song)
        }
      }
    }
    if (query.isBlank()) {
      val upcoming = engine.queue.drop(engine.index + 1).filter { it.id !in used }.take(10)
      if (upcoming.isNotEmpty()) {
        Text("De tu cola", color = Faded, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        LazyColumn { items(upcoming, key = { it.id }) { row(it) } }
      }
    } else SearchResults(rememberSearch(query), row)
  }
}

@Composable
private fun MixCard(
  song: Song,
  volume: Float,
  sound: SoundStyle,
  accent: Color,
  onVolume: (Float) -> Unit,
  onEffects: () -> Unit,
  onRemove: (() -> Unit)? = null,
  extra: @Composable () -> Unit = {},
) {
  Column(
    Modifier.fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .background(GlassFill)
      .padding(horizontal = 6.dp, vertical = 4.dp)
  ) {
    SongRow(song) {
      PlainIconButton(
        Res.drawable.tune,
        "Efecto de ${song.title}: ${sound.effect.label}",
        if (sound.effect == SoundEffect.NONE) Faded else accent,
        18.dp,
        onClick = onEffects,
      )
      if (onRemove != null) {
        PlainIconButton(
          Res.drawable.close,
          "Quitar ${song.title}",
          size = 18.dp,
          onClick = onRemove,
        )
      }
    }
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(painterResource(Res.drawable.volume_up), "Volumen", Modifier.size(18.dp), tint = Faded)
      SlimSlider(volume, 1f, accent, true, onVolume, Modifier.weight(1f).padding(horizontal = 10.dp))
      Text(
        "${(volume * 100).toInt()}%",
        color = Faded,
        fontSize = 12.sp,
        modifier = Modifier.width(36.dp),
      )
    }
    Box(Modifier.padding(horizontal = 8.dp)) { extra() }
  }
}

/** Sound effects. With mixed songs, [target] says which one is being changed (null: main). */
@Composable
fun EffectsPanel(
  engine: PlayerEngine,
  accent: Color,
  target: String?,
  onTarget: (String?) -> Unit,
  onClose: () -> Unit,
) {
  val layer = engine.layers.firstOrNull { it.song.id == target }
  val sound = layer?.sound ?: engine.mainSound
  val change = { new: SoundStyle -> engine.changeSound(layer?.song?.id, new) }
  PanelFrame("Efectos", onClose) {
    Column(
      Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (engine.layers.isNotEmpty()) {
        Text("Canción", color = Faded, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(
          Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          engine.current?.let { SongChip(it, layer == null) { onTarget(null) } }
          engine.layers.forEach {
            SongChip(it.song, it.song.id == layer?.song?.id) { onTarget(it.song.id) }
          }
        }
        Spacer(Modifier.height(4.dp))
      }
      val tile: @Composable (SoundEffect, Modifier) -> Unit = { effect, modifier ->
        EffectTile(effect, effect == sound.effect, modifier) { change(sound.copy(effect = effect)) }
      }
      tile(SoundEffect.NONE, Modifier.fillMaxWidth())
      (SoundEffect.entries - SoundEffect.NONE).chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          row.forEach { tile(it, Modifier.weight(1f)) }
        }
      }
    }
    if (sound.effect != SoundEffect.NONE) {
      Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Intensidad", color = Color.White, fontSize = 14.sp)
        SlimSlider(
          sound.intensity,
          1f,
          accent,
          true,
          { change(sound.copy(intensity = it)) },
          Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Text(
          "${(sound.intensity * 100).toInt()}%",
          color = Faded,
          fontSize = 12.sp,
          modifier = Modifier.width(36.dp),
        )
      }
    }
  }
}

@Composable
private fun SongChip(song: Song, selected: Boolean, onClick: () -> Unit) {
  Text(
    song.title,
    color = if (selected) Color.Black else Color.White,
    fontSize = 13.sp,
    fontWeight = FontWeight.SemiBold,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier =
      Modifier.clip(CircleShape)
        .background(if (selected) Color.White else GlassFill)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp)
        .widthIn(max = 130.dp),
  )
}

@Composable
private fun EffectTile(
  effect: SoundEffect,
  selected: Boolean,
  modifier: Modifier,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(16.dp)
  Column(
    modifier
      .clip(shape)
      .background(GlassFill)
      .border(2.dp, if (selected) Color.White else Color.Transparent, shape)
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 10.dp)
  ) {
    Text(effect.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Text(
      effect.description,
      color = Faded,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      minLines = if (effect == SoundEffect.NONE) 1 else 2,
    )
  }
}

@Composable
fun StylePanel(settings: AppSettings, onClose: () -> Unit) {
  val data = settings.data
  PanelFrame("Estilo", onClose) {
    Column(
      Modifier.verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("Tema de color", color = Faded, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
      ImmersiveTheme.entries.chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          row.forEach { theme ->
            ThemeTile(theme, theme == data.theme, Modifier.weight(1f)) {
              settings.update { it.copy(theme = theme) }
            }
          }
        }
      }
      Spacer(Modifier.height(4.dp))
      SwitchRow("Letra grande", data.lyricsFocus) { on ->
        settings.update { it.copy(lyricsFocus = on) }
      }
      SwitchRow("Atenuar las otras portadas", data.dimOthers) { on ->
        settings.update { it.copy(dimOthers = on) }
      }
      SwitchRow("Foto del álbum de fondo", data.backdrop) { on ->
        settings.update { it.copy(backdrop = on) }
      }
      SwitchRow("Reloj", data.clock) { on -> settings.update { it.copy(clock = on) } }
      Spacer(Modifier.height(4.dp))
      Text("Teclado", color = Faded, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
      Text(
        "Espacio: pausa\n← →: retroceder o adelantar 5 s\nCtrl + ← →: canción anterior o siguiente\n↑ ↓: volumen\nCtrl + F: buscar\nTeclas multimedia: pausa, anterior y siguiente",
        color = Color.White,
        fontSize = 13.sp,
        lineHeight = 21.sp,
      )
    }
  }
}

@Composable
private fun ThemeTile(
  theme: ImmersiveTheme,
  selected: Boolean,
  modifier: Modifier,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(16.dp)
  Column(
    modifier
      .clip(shape)
      .background(GlassFill)
      .border(2.dp, if (selected) Color.White else Color.Transparent, shape)
      .clickable(onClick = onClick)
      .padding(vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      Modifier.size(28.dp)
        .clip(CircleShape)
        .background(
          if (theme == ImmersiveTheme.ALBUM) {
            Brush.linearGradient(listOf(Color(0xFFFF8A65), Color(0xFFB388FF), Color(0xFF4FC3F7)))
          } else Brush.linearGradient(listOf(theme.glow, theme.base))
        )
    )
    Spacer(Modifier.height(6.dp))
    Text(theme.label, color = Color.White, fontSize = 12.sp)
  }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
    Switch(checked, onChange)
  }
}
