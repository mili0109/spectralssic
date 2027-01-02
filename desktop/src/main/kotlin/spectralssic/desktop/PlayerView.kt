package spectralssic.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource
import spectralssic.desktop.resources.Res
import spectralssic.desktop.resources.bbh_bartle_regular
import spectralssic.desktop.resources.close
import spectralssic.desktop.resources.favorite
import spectralssic.desktop.resources.favorite_border
import spectralssic.desktop.resources.pause
import spectralssic.desktop.resources.play
import spectralssic.desktop.resources.repeat
import spectralssic.desktop.resources.repeat_one
import spectralssic.desktop.resources.shuffle
import spectralssic.desktop.resources.skip_next
import spectralssic.desktop.resources.skip_previous
import spectralssic.desktop.resources.volume_off
import spectralssic.desktop.resources.volume_up

private val CoverShape = RoundedCornerShape(24.dp)
private const val COVER_ASPECT = 0.8f
private const val NEIGHBOR_PAGES = 2
private const val MINUTE_MS = 60_000L
private val SideBySideWidth = 760.dp

/** Full-window background: the cover out of focus, tinted with the chosen color. */
@Composable
fun Backdrop(song: Song?, settings: SettingsData, colors: ImmersiveColors) {
  Box(
    Modifier.fillMaxSize()
      .background(
        Brush.verticalGradient(
          listOf(lerp(colors.base, colors.accent, 0.35f), colors.base, Color.Black)
        )
      )
  )
  if (settings.backdrop && song?.thumbnail != null) {
    AsyncImage(
      model = song.thumbnail.coverSize(96),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize().blur(60.dp),
    )
    if (settings.theme != ImmersiveTheme.ALBUM) {
      Box(Modifier.fillMaxSize().background(colors.base.copy(alpha = 0.7f)))
    }
  }
  Box(
    Modifier.fillMaxSize()
      .background(
        Brush.verticalGradient(
          0f to Color.Black.copy(alpha = 0.45f),
          0.35f to Color.Black.copy(alpha = 0.5f),
          1f to Color.Black.copy(alpha = 0.75f),
        )
      )
  )
}

/** Covers and lyrics, side by side when there is room. */
@Composable
fun PlayerView(
  engine: PlayerEngine,
  settings: SettingsData,
  accent: Color,
  onToggleLayout: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val focus by animateFloatAsState(if (settings.lyricsFocus) 1f else 0f, tween(450))
  BoxWithConstraints(modifier) {
    if (maxWidth >= SideBySideWidth) {
      Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Carousel(
          engine,
          settings.dimOthers,
          0.5f,
          onToggleLayout,
          Modifier.weight(1.25f - 0.65f * focus).fillMaxHeight(),
        )
        BigLyrics(
          engine,
          accent,
          settings.lyricsFocus,
          Modifier.weight(1f).padding(start = 28.dp, end = 20.dp),
        )
      }
    } else {
      Column(Modifier.fillMaxSize()) {
        Carousel(
          engine,
          settings.dimOthers,
          0.6f,
          onToggleLayout,
          Modifier.weight(1.8f - 1.1f * focus).fillMaxWidth(),
        )
        BigLyrics(
          engine,
          accent,
          settings.lyricsFocus,
          Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp),
        )
      }
    }
  }
}

@Composable
fun Clock() {
  val now by
    produceState(LocalDateTime.now()) {
      while (true) {
        delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
        value = LocalDateTime.now()
      }
    }
  val locale = Locale.of("es")
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(
      now.format(DateTimeFormatter.ofPattern("EEE d MMM", locale)).uppercase(locale),
      color = Color.White.copy(alpha = 0.85f),
      fontSize = 11.sp,
      letterSpacing = 1.sp,
      fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.width(10.dp))
    Text(
      now.format(DateTimeFormatter.ofPattern("H:mm")),
      color = Color.White,
      style =
        TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, drawStyle = Stroke(width = 2f)),
    )
  }
}

@Composable
private fun Carousel(
  engine: PlayerEngine,
  dimOthers: Boolean,
  coverFraction: Float,
  onCoverClick: () -> Unit,
  modifier: Modifier,
) {
  val queue = engine.queue
  val index = engine.index
  val pager = rememberPagerState(index.coerceAtLeast(0)) { queue.size.coerceAtLeast(1) }
  LaunchedEffect(index, queue.size) {
    if (index !in queue.indices || pager.currentPage == index) return@LaunchedEffect
    if (abs(pager.currentPage - index) > NEIGHBOR_PAGES) pager.scrollToPage(index)
    else pager.animateScrollToPage(index)
  }

  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val coverWidth =
      minOf(maxWidth * coverFraction, (maxHeight - 24.dp).coerceAtLeast(48.dp) * COVER_ASPECT)
    HorizontalPager(
      state = pager,
      pageSize = PageSize.Fixed(coverWidth),
      contentPadding = PaddingValues(horizontal = (maxWidth - coverWidth) / 2),
      beyondViewportPageCount = NEIGHBOR_PAGES,
      userScrollEnabled = false,
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxSize(),
    ) { page ->
      val song = queue.getOrNull(page)
      val distance by remember {
        derivedStateOf { abs(pager.currentPage - page + pager.currentPageOffsetFraction) }
      }
      Box(
        Modifier.zIndex(-distance).width(coverWidth).aspectRatio(COVER_ASPECT).graphicsLayer {
          // Positive for covers on the right of the centered one.
          val offset = page - pager.currentPage - pager.currentPageOffsetFraction
          val away = abs(offset).coerceAtMost(3f)
          scaleX = 1f - 0.14f * away
          scaleY = scaleX
          rotationY = (offset * -26f).coerceIn(-40f, 40f)
          cameraDistance = 14f * density
          // Pull the neighbors in so they overlap instead of leaving the view.
          translationX = -offset * size.width * 0.42f
          val farAlpha = if (dimOthers) 0.22f else 0.85f
          alpha =
            if (away <= 1f) 1f + (farAlpha - 1f) * away
            else (farAlpha * (1f - (away - 1f) * 0.5f)).coerceAtLeast(0f)
        }
      ) {
        if (song != null) {
          Cover(song) { if (page == engine.index) onCoverClick() else engine.playAt(page) }
        }
      }
    }
  }
}

@Composable
private fun Cover(song: Song, onClick: () -> Unit) {
  Box(
    Modifier.fillMaxSize()
      .clip(CoverShape)
      .background(Color.DarkGray)
      .border(1.dp, GlassBorder, CoverShape)
      .clickable(onClick = onClick)
  ) {
    AsyncImage(
      model = song.thumbnail?.coverSize(720),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize(),
    )
    Column(
      Modifier.align(Alignment.BottomStart)
        .fillMaxWidth()
        .background(
          Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
        )
        .padding(start = 18.dp, end = 18.dp, top = 36.dp, bottom = 16.dp)
    ) {
      Text(
        song.title,
        color = Color.White,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        song.artist,
        color = Color.White.copy(alpha = 0.8f),
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** Each line takes the next look, so the lyrics keep changing as in a lyric video. */
@Composable
private fun lyricStyle(index: Int, accent: Color): Pair<TextStyle, Boolean> {
  val display = FontFamily(Font(Res.font.bbh_bartle_regular))
  return when (index.mod(4)) {
    0 -> TextStyle(fontWeight = FontWeight.Black, color = Color.White) to false
    1 ->
      TextStyle(
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Bold,
        color = accent,
      ) to false
    2 -> TextStyle(fontWeight = FontWeight.ExtraBold, color = accent) to false
    else -> TextStyle(fontFamily = display, color = Color.White) to true
  }
}

private sealed interface LyricsState {
  data object Loading : LyricsState

  data class Ready(val lines: List<LyricLine>) : LyricsState
}

@Composable
private fun BigLyrics(engine: PlayerEngine, accent: Color, large: Boolean, modifier: Modifier) {
  val song = engine.current
  var state by remember(song?.id) { mutableStateOf<LyricsState>(LyricsState.Loading) }
  LaunchedEffect(song?.id) {
    if (song != null) state = LyricsState.Ready(MusicRepository.lyrics(song))
  }

  Box(modifier, contentAlignment = Alignment.CenterStart) {
    val lines = (state as? LyricsState.Ready)?.lines
    if (lines.isNullOrEmpty()) {
      Text(
        if (lines == null) "Buscando la letra…" else "Sin letra sincronizada",
        color = Color.White.copy(alpha = 0.5f),
        fontSize = 15.sp,
      )
      return@Box
    }
    val index by remember(lines) {
      derivedStateOf { lines.indexOfLast { it.timeMs <= engine.positionMs + LYRICS_LEAD_MS } }
    }
    AnimatedContent(
      targetState = index,
      transitionSpec = {
        (fadeIn(tween(280)) + slideInVertically(tween(280)) { it / 4 }).togetherWith(
          fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 4 }
        )
      },
    ) { current ->
      Column(verticalArrangement = Arrangement.spacedBy(if (large) 14.dp else 8.dp)) {
        SideLine(lines.getOrNull(current - 1)?.text, large)
        lines.getOrNull(current)?.let { line ->
          val (style, display) = lyricStyle(current, accent)
          // The display font is about half as wide again as the others.
          val fontSize = (if (large) 50.sp else 34.sp) * (if (display) 0.7f else 1f)
          Text(
            if (display) line.text.uppercase() else line.text,
            style = style.copy(fontSize = fontSize, lineHeight = fontSize * 1.14f),
            maxLines = if (large) 5 else 4,
            overflow = TextOverflow.Ellipsis,
          )
        }
        SideLine(lines.getOrNull(current + 1)?.text, large)
      }
    }
  }
}

/** Shows each line slightly early, as the eye needs a moment to reach it. */
private const val LYRICS_LEAD_MS = 150

@Composable
private fun SideLine(text: String?, large: Boolean) {
  if (text == null) return
  Text(
    text,
    color = Color.White.copy(alpha = 0.55f),
    fontSize = if (large) 21.sp else 16.sp,
    fontWeight = FontWeight.SemiBold,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
fun ControlBar(
  engine: PlayerEngine,
  accent: Color,
  isLiked: (Song) -> Boolean,
  onLike: (Song) -> Unit,
  onVolume: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val song = engine.current ?: return
  val shape = RoundedCornerShape(28.dp)
  Row(
    modifier
      .fillMaxWidth()
      .clip(shape)
      .background(GlassFill)
      .border(1.dp, GlassBorder, shape)
      .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AsyncImage(
      model = song.thumbnail?.coverSize(120),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(GlassFill),
    )
    SongText(song, Modifier.width(150.dp).padding(start = 12.dp, end = 4.dp))
    val liked = isLiked(song)
    PlainIconButton(
      if (liked) Res.drawable.favorite else Res.drawable.favorite_border,
      if (liked) "Quitar de Me gusta" else "Me gusta",
      tint = if (liked) accent else Color.White,
      size = 20.dp,
    ) {
      onLike(song)
    }
    PlainIconButton(
      Res.drawable.skip_previous,
      "Anterior",
      size = 26.dp,
      onClick = engine::previous,
    )
    PlayButton(engine)
    PlainIconButton(
      Res.drawable.skip_next,
      "Siguiente",
      size = 26.dp,
      enabled = engine.index < engine.queue.lastIndex || engine.repeat == RepeatMode.ALL,
      onClick = engine::next,
    )
    PositionSlider(
      engine.positionMs,
      engine.durationMs,
      accent,
      engine::seekTo,
      Modifier.weight(1f).padding(horizontal = 10.dp),
    )
    PlainIconButton(
      Res.drawable.shuffle,
      "Mezclar el orden de la cola",
      size = 20.dp,
      onClick = engine::shuffleUpcoming,
    )
    PlainIconButton(
      if (engine.repeat == RepeatMode.ONE) Res.drawable.repeat_one else Res.drawable.repeat,
      when (engine.repeat) {
        RepeatMode.OFF -> "Repetir: no"
        RepeatMode.ALL -> "Repetir: toda la cola"
        RepeatMode.ONE -> "Repetir: esta canción"
      },
      tint = if (engine.repeat == RepeatMode.OFF) Color.White else accent,
      size = 20.dp,
      onClick = engine::cycleRepeat,
    )
    var beforeMute by remember { mutableStateOf(0.8f) }
    val muted = engine.masterVolume == 0f
    PlainIconButton(
      if (muted) Res.drawable.volume_off else Res.drawable.volume_up,
      if (muted) "Activar sonido" else "Silenciar",
      size = 20.dp,
    ) {
      if (muted) onVolume(beforeMute)
      else {
        beforeMute = engine.masterVolume
        onVolume(0f)
      }
    }
    SlimSlider(engine.masterVolume, 1f, accent, live = true, onVolume, Modifier.width(96.dp))
  }
}

@Composable
private fun PlayButton(engine: PlayerEngine) {
  Box(
    Modifier.padding(horizontal = 4.dp)
      .size(48.dp)
      .clip(CircleShape)
      .background(Color.White)
      .clickable(onClick = engine::togglePlay),
    contentAlignment = Alignment.Center,
  ) {
    if (engine.isPlaying && engine.status == TrackStatus.LOADING) {
      CircularProgressIndicator(Modifier.size(24.dp), color = Color.Black, strokeWidth = 3.dp)
    } else {
      Icon(
        painterResource(if (engine.isPlaying) Res.drawable.pause else Res.drawable.play),
        if (engine.isPlaying) "Pausa" else "Reproducir",
        tint = Color.Black,
        modifier = Modifier.size(26.dp),
      )
    }
  }
}

/** Says that there is a newer version; stays until the user decides. */
@Composable
fun UpdateBar(update: Update, onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
  Row(
    modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xF2222222)).padding(start = 18.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text("Hay una versión nueva: ${update.version}", color = Color.White, fontSize = 13.sp)
    TextButton(onClick = onOpen) { Text("Descargar") }
    PlainIconButton(Res.drawable.close, "Ahora no", size = 16.dp, onClick = onDismiss)
  }
}

@Composable
fun MessageBar(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
  LaunchedEffect(text) {
    delay(4_000)
    onDismiss()
  }
  Row(
    modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xF2222222)).padding(start = 18.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text, color = Color.White, fontSize = 13.sp)
    PlainIconButton(Res.drawable.close, "Cerrar aviso", size = 16.dp, onClick = onDismiss)
  }
}
