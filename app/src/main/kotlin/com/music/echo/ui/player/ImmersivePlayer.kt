package echo.music.iad1tya.ui.player

import android.text.format.DateFormat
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
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dagger.hilt.android.EntryPointAccessors
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.ImmersiveClockKey
import echo.music.iad1tya.constants.ImmersiveDimOthersKey
import echo.music.iad1tya.constants.ImmersiveLyricsFocusKey
import echo.music.iad1tya.db.entities.LyricsEntity
import echo.music.iad1tya.di.LyricsHelperEntryPoint
import echo.music.iad1tya.extensions.metadata
import echo.music.iad1tya.lyrics.LyricsUtils.parseLyrics
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.menu.MixSheet
import echo.music.iad1tya.ui.menu.SoundEffectsSheet
import echo.music.iad1tya.ui.utils.resize
import echo.music.iad1tya.utils.makeTimeString
import echo.music.iad1tya.utils.rememberPreference
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val GlassFill = Color.White.copy(alpha = 0.14f)
private val GlassBorder = Color.White.copy(alpha = 0.28f)
private val CoverShape = RoundedCornerShape(24.dp)
private const val COVER_ASPECT = 0.8f
private const val NEIGHBOR_PAGES = 2

/** Carousel player: queue covers in perspective, large synced lyrics and a glass control bar. */
@Composable
fun ImmersivePlayer(
  mediaMetadata: MediaMetadata,
  positionProvider: () -> Long,
  duration: Long,
  isPlaying: Boolean,
  isGuest: Boolean,
  isCasting: Boolean,
  onSeek: (Long) -> Unit,
  onOpenMenu: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = rememberImmersiveColors(mediaMetadata.thumbnailUrl)
  var lyricsFocus by rememberPreference(ImmersiveLyricsFocusKey, false)
  val controls: @Composable (Boolean) -> Unit = { compact ->
    ControlBar(
      mediaMetadata = mediaMetadata,
      positionProvider = positionProvider,
      duration = duration,
      isPlaying = isPlaying,
      isGuest = isGuest,
      accent = colors.accent,
      compact = compact,
      onSeek = onSeek,
      onOpenMenu = onOpenMenu,
    )
  }

  BoxWithConstraints(modifier.fillMaxSize()) {
    val coverProgress by
      animateFloatAsState(if (lyricsFocus) 1f else 0f, tween(450), label = "immersiveLayout")
    if (maxWidth > maxHeight) {
      Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Header(compact = true)
        Row(
          Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Carousel(
            mediaMetadata = mediaMetadata,
            coverFraction = 0.5f,
            swipeEnabled = !isGuest && !isCasting,
            isPlaying = isPlaying,
            onCoverClick = { lyricsFocus = !lyricsFocus },
            modifier = Modifier.weight(1.1f - 0.5f * coverProgress).fillMaxHeight(),
          )
          BigLyrics(
            mediaMetadata = mediaMetadata,
            positionProvider = positionProvider,
            accent = colors.accent,
            large = lyricsFocus,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
          )
        }
        controls(true)
      }
    } else {
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(compact = false, modifier = Modifier.padding(horizontal = 20.dp))
        Carousel(
          mediaMetadata = mediaMetadata,
          coverFraction = 0.68f,
          swipeEnabled = !isGuest && !isCasting,
          isPlaying = isPlaying,
          onCoverClick = { lyricsFocus = !lyricsFocus },
          modifier = Modifier.weight(1.8f - 1.1f * coverProgress).fillMaxWidth(),
        )
        BigLyrics(
          mediaMetadata = mediaMetadata,
          positionProvider = positionProvider,
          accent = colors.accent,
          large = lyricsFocus,
          modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp),
        )
        Box(Modifier.padding(horizontal = 20.dp)) { controls(false) }
        Spacer(Modifier.height(8.dp))
      }
    }
  }
}

@Composable
private fun Header(compact: Boolean, modifier: Modifier = Modifier) {
  val menuState = LocalMenuState.current
  val playerConnection = LocalPlayerConnection.current ?: return
  val mix by playerConnection.mixState.collectAsState()
  val showClock by rememberPreference(ImmersiveClockKey, true)

  Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    GlassButton(R.drawable.palette, stringResource(R.string.immersive_style)) {
      menuState.show { ImmersiveStyleSheet(onDismiss = menuState::dismiss) }
    }
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
      if (showClock) Clock(compact)
    }
    GlassButton(R.drawable.tune, stringResource(R.string.sound_effects)) {
      menuState.show { SoundEffectsSheet() }
    }
    Spacer(Modifier.width(8.dp))
    Box {
      GlassButton(R.drawable.graphic_eq, stringResource(R.string.mix_add_song)) {
        menuState.show { MixSheet() }
      }
      if (mix.isActive) {
        Text(
          text = mix.songCount.toString(),
          color = Color.Black,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center,
          lineHeight = 18.sp,
          modifier =
            Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(Color.White),
        )
      }
    }
  }
}

@Composable
private fun GlassButton(icon: Int, description: String, onClick: () -> Unit) {
  IconButton(
    onClick = onClick,
    modifier =
      Modifier.size(48.dp)
        .clip(CircleShape)
        .background(GlassFill)
        .border(1.dp, GlassBorder, CircleShape),
  ) {
    Icon(
      painterResource(icon),
      contentDescription = description,
      tint = Color.White,
      modifier = Modifier.size(22.dp),
    )
  }
}

@Composable
private fun Clock(compact: Boolean) {
  val context = LocalContext.current
  val locale = LocalConfiguration.current.locales[0]
  val now by
    produceState(Date()) {
      while (true) {
        delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
        value = Date()
      }
    }
  val timePattern = if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
  val time = SimpleDateFormat(timePattern, locale).format(now)
  val date =
    SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale)
      .format(now)
      .uppercase(locale)

  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      date,
      color = Color.White.copy(alpha = 0.85f),
      fontSize = 11.sp,
      letterSpacing = 1.sp,
      fontWeight = FontWeight.SemiBold,
      lineHeight = 14.sp,
    )
    Text(
      time,
      color = Color.White,
      style =
        TextStyle(
          fontSize = if (compact) 26.sp else 44.sp,
          fontWeight = FontWeight.Bold,
          drawStyle = Stroke(width = if (compact) 2f else 3f),
        ),
    )
  }
}

private const val MINUTE_MS = 60_000L

@Composable
private fun Carousel(
  mediaMetadata: MediaMetadata,
  coverFraction: Float,
  swipeEnabled: Boolean,
  isPlaying: Boolean,
  onCoverClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val scope = rememberCoroutineScope()
  val windows by playerConnection.queueWindows.collectAsState()
  val currentIndex by playerConnection.currentWindowIndex.collectAsState()
  val dimOthers by rememberPreference(ImmersiveDimOthersKey, false)
  val playing by rememberUpdatedState(isPlaying)

  val pager =
    rememberPagerState(initialPage = currentIndex.coerceAtLeast(0)) { windows.size.coerceAtLeast(1) }
  var userDragged by remember { mutableStateOf(false) }

  LaunchedEffect(pager) {
    pager.interactionSource.interactions.filterIsInstance<DragInteraction.Start>().collect {
      userDragged = true
    }
  }
  // The queue moved on by itself: follow it.
  LaunchedEffect(currentIndex, windows.size) {
    if (currentIndex !in windows.indices || pager.currentPage == currentIndex) return@LaunchedEffect
    userDragged = false
    if (abs(pager.currentPage - currentIndex) > NEIGHBOR_PAGES) pager.scrollToPage(currentIndex)
    else pager.animateScrollToPage(currentIndex)
  }
  // The user settled on another cover: play it.
  LaunchedEffect(pager) {
    snapshotFlow { pager.settledPage to pager.isScrollInProgress }
      .collect { (page, scrolling) ->
        if (scrolling || !userDragged) return@collect
        userDragged = false
        val window = playerConnection.queueWindows.value.getOrNull(page) ?: return@collect
        if (page == playerConnection.currentWindowIndex.value) return@collect
        val resume = playing
        playerConnection.player.seekToDefaultPosition(window.firstPeriodIndex)
        if (playerConnection.player.playbackState == Player.STATE_IDLE) {
          playerConnection.player.prepare()
        }
        if (resume) playerConnection.player.playWhenReady = true
      }
  }

  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val coverWidth: Dp =
      minOf(maxWidth * coverFraction, (maxHeight - 24.dp).coerceAtLeast(48.dp) * COVER_ASPECT)
    HorizontalPager(
      state = pager,
      pageSize = PageSize.Fixed(coverWidth),
      contentPadding = PaddingValues(horizontal = (maxWidth - coverWidth) / 2),
      beyondViewportPageCount = NEIGHBOR_PAGES,
      userScrollEnabled = swipeEnabled,
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxSize(),
    ) { page ->
      val song =
        if (page == currentIndex || windows.isEmpty()) mediaMetadata
        else windows.getOrNull(page)?.mediaItem?.metadata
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
          // Pull the neighbors in so they overlap instead of leaving the screen.
          translationX = -offset * size.width * 0.42f
          val farAlpha = if (dimOthers) 0.22f else 0.85f
          alpha =
            if (away <= 1f) 1f + (farAlpha - 1f) * away
            else (farAlpha * (1f - (away - 1f) * 0.5f)).coerceAtLeast(0f)
        }
      ) {
        if (song != null) {
          Cover(song) {
            if (page == pager.currentPage) {
              onCoverClick()
            } else if (swipeEnabled) {
              scope.launch {
                userDragged = true
                pager.animateScrollToPage(page)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Cover(song: MediaMetadata, onClick: () -> Unit) {
  Box(
    Modifier.fillMaxSize()
      .clip(CoverShape)
      .background(Color.DarkGray)
      .border(1.dp, GlassBorder, CoverShape)
      .clickable(onClick = onClick)
  ) {
    AsyncImage(
      model = song.thumbnailUrl?.resize(720, 720),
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
        .padding(start = 16.dp, end = 16.dp, top = 32.dp, bottom = 14.dp)
    ) {
      Text(
        song.title,
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        song.artists.joinToString { it.name },
        color = Color.White.copy(alpha = 0.8f),
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

private val DisplayFont = FontFamily(Font(R.font.bbh_bartle_regular))

/** Each line takes the next look, so the lyrics keep changing as in a lyric video. */
private fun lyricStyle(index: Int, accent: Color): Pair<TextStyle, (String) -> String> =
  when (index % 4) {
    0 ->
      TextStyle(fontWeight = FontWeight.Black, color = Color.White, letterSpacing = (-0.5).sp) to
        { it }
    1 ->
      TextStyle(
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Bold,
        color = accent,
      ) to { it }
    2 -> TextStyle(fontWeight = FontWeight.ExtraBold, color = accent) to { it }
    else -> TextStyle(fontFamily = DisplayFont, color = Color.White) to { it.uppercase() }
  }

@Composable
private fun BigLyrics(
  mediaMetadata: MediaMetadata,
  positionProvider: () -> Long,
  accent: Color,
  large: Boolean,
  modifier: Modifier = Modifier,
) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val entity by playerConnection.currentLyrics.collectAsState(initial = null)
  val song by playerConnection.currentSong.collectAsState(initial = null)
  LoadMissingLyrics(mediaMetadata, missing = entity == null)

  val lines =
    remember(entity) {
      val text = entity?.lyrics?.trim()
      if (text.isNullOrEmpty() || !text.startsWith("[")) emptyList()
      else parseLyrics(text).filter { it.text.isNotBlank() }
    }
  val offset by rememberUpdatedState(song?.song?.lyricsOffset ?: 0)
  val index by
    remember(lines) {
      derivedStateOf {
        val position = positionProvider() + offset
        lines.indexOfLast { it.time <= position }
      }
    }

  Box(modifier, contentAlignment = Alignment.CenterStart) {
    if (lines.isEmpty()) {
      if (large && entity != null) {
        Text(
          stringResource(R.string.immersive_no_lyrics),
          color = Color.White.copy(alpha = 0.7f),
          style = MaterialTheme.typography.titleMedium,
        )
      }
      return@Box
    }
    AnimatedContent(
      targetState = index,
      transitionSpec = {
        (fadeIn(tween(280)) + slideInVertically(tween(280)) { it / 4 }).togetherWith(
          fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 4 }
        )
      },
      label = "immersiveLyrics",
    ) { current ->
      Column(verticalArrangement = Arrangement.spacedBy(if (large) 10.dp else 4.dp)) {
        SideLine(lines.getOrNull(current - 1)?.text, large)
        val text = lines.getOrNull(current)?.text
        if (text != null) {
          val (style, transform) = lyricStyle(current, accent)
          // The display font is about half as wide again as the others.
          val scale = if (style.fontFamily == DisplayFont) 0.7f else 1f
          val fontSize = (if (large) 38.sp else 26.sp) * scale
          Text(
            text = transform(text),
            style = style.copy(fontSize = fontSize, lineHeight = fontSize * 1.12f),
            maxLines = if (large) 5 else 3,
            overflow = TextOverflow.Ellipsis,
          )
        }
        SideLine(lines.getOrNull(current + 1)?.text, large)
      }
    }
  }
}

@Composable
private fun SideLine(text: String?, large: Boolean) {
  if (text == null) return
  Text(
    text,
    color = Color.White.copy(alpha = 0.6f),
    fontSize = if (large) 18.sp else 14.sp,
    fontWeight = FontWeight.SemiBold,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
private fun LoadMissingLyrics(mediaMetadata: MediaMetadata, missing: Boolean) {
  val context = LocalContext.current
  val database = LocalDatabase.current
  LaunchedEffect(mediaMetadata.id, missing) {
    if (!missing) return@LaunchedEffect
    delay(500)
    withContext(Dispatchers.IO) {
      try {
        if (database.lyrics(mediaMetadata.id).firstOrNull() != null) return@withContext
        val helper =
          EntryPointAccessors.fromApplication(
              context.applicationContext,
              LyricsHelperEntryPoint::class.java,
            )
            .lyricsHelper()
        val found = helper.getLyrics(mediaMetadata)
        database.query {
          upsert(LyricsEntity(mediaMetadata.id, found.lyrics ?: "", found.providerName))
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // No lyrics is a normal outcome; the player just shows none.
      }
    }
  }
}

@Composable
private fun ControlBar(
  mediaMetadata: MediaMetadata,
  positionProvider: () -> Long,
  duration: Long,
  isPlaying: Boolean,
  isGuest: Boolean,
  accent: Color,
  compact: Boolean,
  onSeek: (Long) -> Unit,
  onOpenMenu: () -> Unit,
) {
  val shape = RoundedCornerShape(if (compact) 28.dp else 32.dp)
  val surface =
    Modifier.fillMaxWidth()
      .clip(shape)
      .background(GlassFill)
      .border(1.dp, GlassBorder, shape)
      .padding(horizontal = 14.dp, vertical = if (compact) 4.dp else 12.dp)

  if (compact) {
    Row(surface, verticalAlignment = Alignment.CenterVertically) {
      TransportButtons(isPlaying, isGuest, compact = true)
      SongInfo(mediaMetadata, Modifier.width(150.dp).padding(horizontal = 8.dp))
      SeekBar(positionProvider, duration, accent, !isGuest, onSeek, Modifier.weight(1f))
      LikeAndMenu(onOpenMenu)
    }
  } else {
    Column(surface, horizontalAlignment = Alignment.CenterHorizontally) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        SongInfo(mediaMetadata, Modifier.weight(1f))
        LikeAndMenu(onOpenMenu)
      }
      SeekBar(positionProvider, duration, accent, !isGuest, onSeek, Modifier.fillMaxWidth())
      TransportButtons(isPlaying, isGuest, compact = false)
    }
  }
}

@Composable
private fun SongInfo(song: MediaMetadata, modifier: Modifier = Modifier) {
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    AsyncImage(
      model = song.thumbnailUrl,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)),
    )
    Spacer(Modifier.width(10.dp))
    Column {
      Text(
        song.title,
        color = Color.White,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        song.artists.joinToString { it.name },
        color = Color.White.copy(alpha = 0.7f),
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun LikeAndMenu(onOpenMenu: () -> Unit) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val song by playerConnection.currentSong.collectAsState(initial = null)
  val liked = song?.song?.liked == true
  IconButton(onClick = playerConnection::toggleLike) {
    Icon(
      painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
      contentDescription = stringResource(R.string.action_like),
      tint = if (liked) MaterialTheme.colorScheme.error else Color.White,
    )
  }
  IconButton(onClick = onOpenMenu) {
    Icon(
      painterResource(R.drawable.more_vert),
      contentDescription = stringResource(R.string.more_options),
      tint = Color.White,
    )
  }
}

@Composable
private fun TransportButtons(isPlaying: Boolean, isGuest: Boolean, compact: Boolean) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val playbackState by playerConnection.playbackState.collectAsState()
  val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
  val canSkipNext by playerConnection.canSkipNext.collectAsState()
  val isMuted by playerConnection.isMuted.collectAsState()
  val ended = playbackState == Player.STATE_ENDED
  val playSize = if (compact) 44.dp else 64.dp

  Row(
    horizontalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 24.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    SkipButton(
      R.drawable.skip_previous,
      stringResource(R.string.previous),
      canSkipPrevious && !isGuest,
      playerConnection::seekToPrevious,
    )
    Box(
      Modifier.size(playSize).clip(CircleShape).background(Color.White).clickable {
        when {
          // Listen Together guests can't control playback, only silence it.
          isGuest -> playerConnection.toggleMute()
          ended && !isPlaying -> {
            playerConnection.player.seekTo(0, 0)
            playerConnection.play()
          }
          else -> playerConnection.togglePlayPause()
        }
      },
      contentAlignment = Alignment.Center,
    ) {
      val (icon, label) =
        when {
          isGuest && isMuted -> R.drawable.volume_off to R.string.unmute
          isGuest -> R.drawable.volume_up to R.string.mute
          isPlaying -> R.drawable.pause to R.string.pause
          ended -> R.drawable.replay to R.string.play
          else -> R.drawable.play to R.string.play
        }
      Icon(
        painterResource(icon),
        contentDescription = stringResource(label),
        tint = Color.Black,
        modifier = Modifier.size(playSize / 2),
      )
    }
    SkipButton(
      R.drawable.skip_next,
      stringResource(R.string.next),
      canSkipNext && !isGuest,
      playerConnection::seekToNext,
    )
  }
}

@Composable
private fun SkipButton(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
  IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
    Icon(
      painterResource(icon),
      contentDescription = label,
      tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f),
      modifier = Modifier.size(32.dp),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(
  positionProvider: () -> Long,
  duration: Long,
  accent: Color,
  enabled: Boolean,
  onSeek: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  var dragging by remember { mutableStateOf(false) }
  var dragValue by remember { mutableFloatStateOf(0f) }
  val max = duration.coerceAtLeast(1L).toFloat()
  val value = (if (dragging) dragValue else positionProvider().toFloat()).coerceIn(0f, max)
  val timeStyle = MaterialTheme.typography.labelMedium
  val trackColors =
    SliderDefaults.colors(
      activeTrackColor = accent,
      inactiveTrackColor = Color.White.copy(alpha = 0.25f),
      disabledActiveTrackColor = accent,
      disabledInactiveTrackColor = Color.White.copy(alpha = 0.25f),
    )

  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Text(makeTimeString(value.toLong()), color = Color.White.copy(alpha = 0.8f), style = timeStyle)
    Slider(
      value = value,
      valueRange = 0f..max,
      enabled = enabled,
      onValueChange = {
        dragging = true
        dragValue = it
      },
      onValueChangeFinished = {
        onSeek(dragValue.toLong())
        dragging = false
      },
      thumb = { Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White)) },
      track = { state ->
        SliderDefaults.Track(
          sliderState = state,
          modifier = Modifier.height(4.dp),
          enabled = enabled,
          colors = trackColors,
          drawStopIndicator = null,
          thumbTrackGapSize = 0.dp,
        )
      },
      modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
    )
    Text(makeTimeString(duration), color = Color.White.copy(alpha = 0.8f), style = timeStyle)
  }
}
