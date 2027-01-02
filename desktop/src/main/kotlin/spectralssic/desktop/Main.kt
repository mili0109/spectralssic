package spectralssic.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.sun.jna.Function
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import echo.music.dsp.core.effects.SoundEffect
import java.awt.Desktop
import java.awt.Dimension
import java.net.URI
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import spectralssic.desktop.resources.Res
import spectralssic.desktop.resources.app_icon
import spectralssic.desktop.resources.favorite
import spectralssic.desktop.resources.graphic_eq
import spectralssic.desktop.resources.palette
import spectralssic.desktop.resources.queue_music
import spectralssic.desktop.resources.tune

fun main() = application {
  val scope = rememberCoroutineScope()
  val settings = remember { AppSettings() }
  val engine = remember {
    PlayerEngine(scope, onSongStarted = settings::addRecent).apply {
      changeMasterVolume(settings.data.volume)
    }
  }
  val ui = remember { UiState() }
  LaunchedEffect(Unit) { ui.update = Updates.check() }
  val song = engine.current
  // Until something plays, the keys belong to whatever else is playing.
  LaunchedEffect(song != null) {
    if (song != null) MediaKeys.start(engine::togglePlay, engine::next, engine::previous)
  }

  // Many quick changes, such as dragging the volume, end up in a single write.
  LaunchedEffect(settings.data) {
    delay(800)
    settings.save()
  }

  Window(
    onCloseRequest = {
      settings.save()
      engine.release()
      exitApplication()
    },
    state = rememberWindowState(size = DpSize(1240.dp, 780.dp)),
    title = if (song == null) "Spectralssic" else "${song.title} · ${song.artist}",
    icon = painterResource(Res.drawable.app_icon),
    // Before the focused button sees them: space must always mean pause, not "press it again".
    onPreviewKeyEvent = { handleKey(it, engine, settings, ui) },
  ) {
    LaunchedEffect(Unit) {
      window.minimumSize = Dimension(960, 640)
      darkTitleBar(window)
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFB98CFF))) {
      App(engine, settings, ui)
    }
  }
}

private class UiState {
  var panel by mutableStateOf<Panel?>(null)
  var query by mutableStateOf("")
  var typing by mutableStateOf(false)
  var update by mutableStateOf<Update?>(null)
  val searchFocus = FocusRequester()

  /** The mixed song whose effect is being changed; null for the main one. */
  var effectsOf by mutableStateOf<String?>(null)

  fun toggle(target: Panel) {
    panel = target.takeIf { it != panel }
    typing = false
  }
}

private fun handleKey(
  event: KeyEvent,
  engine: PlayerEngine,
  settings: AppSettings,
  ui: UiState,
): Boolean {
  if (event.type != KeyEventType.KeyDown) return false
  if (event.isCtrlPressed && event.key == Key.F) {
    ui.searchFocus.requestFocus()
    return true
  }
  if (ui.typing) return false
  fun volume(change: Float) {
    engine.changeMasterVolume(engine.masterVolume + change)
    settings.update { it.copy(volume = engine.masterVolume) }
  }
  when (event.key) {
    Key.Spacebar -> engine.togglePlay()
    Key.DirectionLeft ->
      if (event.isCtrlPressed) engine.previous()
      else engine.seekTo((engine.positionMs - 5_000).coerceAtLeast(0))
    Key.DirectionRight ->
      if (event.isCtrlPressed) engine.next()
      else engine.seekTo((engine.positionMs + 5_000).coerceAtMost(engine.durationMs))
    Key.DirectionUp -> volume(0.05f)
    Key.DirectionDown -> volume(-0.05f)
    else -> return false
  }
  return true
}

@Composable
private fun App(engine: PlayerEngine, settings: AppSettings, ui: UiState) {
  val data = settings.data
  val song = engine.current
  val colors = rememberImmersiveColors(data.theme, song?.thumbnail)
  val search = rememberSearch(ui.query)
  val focus = LocalFocusManager.current
  val onVolume: (Float) -> Unit = { value ->
    engine.changeMasterVolume(value)
    settings.update { it.copy(volume = value) }
  }

  // A click outside the search box leaves it, which gives the keyboard back to the player.
  Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }) {
    Backdrop(song, data, colors)
    Column(Modifier.fillMaxSize().padding(20.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SearchField(
          value = ui.query,
          hint = "Busca una canción o artista",
          onChange = {
            ui.query = it
            if (it.isNotBlank()) ui.panel = Panel.SEARCH
            else if (ui.panel == Panel.SEARCH) ui.panel = null
          },
          onFocus = { focused ->
            ui.typing = focused
            if (focused && ui.query.isNotBlank()) ui.panel = Panel.SEARCH
          },
          onSubmit = { focus.clearFocus() },
          modifier = Modifier.widthIn(max = 420.dp).weight(1f).focusRequester(ui.searchFocus),
        )
        Box(Modifier.weight(0.6f), contentAlignment = Alignment.Center) {
          if (data.clock) Clock()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          GlassButton(
            Res.drawable.graphic_eq,
            "Juntar canciones",
            ui.panel == Panel.MIX,
            badge = engine.layers.size.takeIf { it > 0 }?.let { "${it + 1}" },
          ) {
            ui.toggle(Panel.MIX)
          }
          val effects =
            (listOf(engine.mainSound) + engine.layers.map { it.sound }).count {
              it.effect != SoundEffect.NONE
            }
          GlassButton(
            Res.drawable.tune,
            "Efectos de sonido",
            ui.panel == Panel.EFFECTS,
            badge = effects.takeIf { it > 0 }?.toString(),
          ) {
            ui.effectsOf = null
            ui.toggle(Panel.EFFECTS)
          }
          GlassButton(Res.drawable.queue_music, "Cola", ui.panel == Panel.QUEUE) {
            ui.toggle(Panel.QUEUE)
          }
          GlassButton(Res.drawable.favorite, "Me gusta", ui.panel == Panel.LIKED) {
            ui.toggle(Panel.LIKED)
          }
          GlassButton(Res.drawable.palette, "Estilo", ui.panel == Panel.STYLE) {
            ui.toggle(Panel.STYLE)
          }
        }
      }
      Row(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp)) {
        Box(Modifier.weight(1f)) {
          if (song == null) StartScreen(data.recent, engine::playWithRadio)
          else {
            PlayerView(
              engine,
              data,
              colors.accent,
              onToggleLayout = { settings.update { it.copy(lyricsFocus = !it.lyricsFocus) } },
              Modifier.fillMaxSize(),
            )
          }
          val message = engine.message
          val update = ui.update
          if (message != null) {
            MessageBar(message, { engine.message = null }, Modifier.align(Alignment.BottomCenter))
          } else if (update != null) {
            UpdateBar(
              update,
              onOpen = {
                runCatching { Desktop.getDesktop().browse(URI(update.page)) }
                ui.update = null
              },
              onDismiss = { ui.update = null },
              Modifier.align(Alignment.BottomCenter),
            )
          }
        }
        AnimatedVisibility(
          ui.panel != null,
          enter = fadeIn() + expandHorizontally(),
          exit = fadeOut() + shrinkHorizontally(),
        ) {
          // Remembered so the panel keeps its content while it closes.
          var shown by remember { mutableStateOf(ui.panel) }
          ui.panel?.let { shown = it }
          val close = {
            ui.panel = null
            ui.typing = false
          }
          Row {
            Spacer(Modifier.width(16.dp))
            when (shown) {
              Panel.SEARCH -> SearchPanel(engine, search, close)
              Panel.QUEUE -> QueuePanel(engine, close)
              Panel.LIKED -> LikedPanel(engine, settings, colors.accent, close)
              Panel.MIX ->
                MixPanel(
                  engine,
                  colors.accent,
                  onTyping = { ui.typing = it },
                  onEffects = {
                    ui.effectsOf = it
                    ui.toggle(Panel.EFFECTS)
                  },
                  close,
                )
              Panel.EFFECTS ->
                EffectsPanel(engine, colors.accent, ui.effectsOf, { ui.effectsOf = it }, close)
              Panel.STYLE -> StylePanel(settings, close)
              null -> Unit
            }
          }
        }
      }
      ControlBar(engine, colors.accent, settings::isLiked, settings::toggleLiked, onVolume)
    }
  }
}

@Composable
private fun StartScreen(recent: List<Song>, onPlay: (Song) -> Unit) {
  Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Spacer(Modifier.height(if (recent.isEmpty()) 150.dp else 20.dp))
    Image(painterResource(Res.drawable.app_icon), null, Modifier.size(84.dp))
    Text("Spectralssic", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black)
    Text("Busca una canción arriba para empezar", color = Faded, fontSize = 15.sp)
    if (recent.isEmpty()) return@Column
    Spacer(Modifier.height(24.dp))
    Text(
      "Escuchadas hace poco",
      color = Color.White,
      fontSize = 17.sp,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp),
    )
    LazyVerticalGrid(GridCells.Adaptive(280.dp)) {
      items(recent, key = { it.id }) { song -> SongRow(song, onClick = { onPlay(song) }) }
    }
  }
}

private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20

/** The player is always dark, so Windows shouldn't put a white bar on top of it. */
private fun darkTitleBar(window: ComposeWindow) {
  runCatching {
    Function.getFunction("dwmapi", "DwmSetWindowAttribute")
      .invokeInt(
        arrayOf(
          Pointer(window.windowHandle),
          DWMWA_USE_IMMERSIVE_DARK_MODE,
          IntByReference(1),
          Int.SIZE_BYTES,
        )
      )
  }
}
