package spectralssic.desktop

import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.lrclib.LrcLib
import com.music.simpmusic.SimpMusicLyrics
import com.music.youlyplus.YouLyPlus
import java.text.Normalizer
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class LyricLine(val timeMs: Long, val text: String)

private val LineStamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
private val WordStamp = Regex("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>")

/** Who sings a line, as some providers mark it: "v1:", "bg:", "{agent:v1}". */
private val SingerMark = Regex("^\\s*(?:v\\d+|bg)\\s*:|\\{agent:[^}]*}|\\{bg}")

/** Lines of a synced (LRC) lyric in order; empty when the text carries no times. */
fun parseSyncedLyrics(text: String): List<LyricLine> =
  text
    .lineSequence()
    .flatMap { line ->
      val stamps = LineStamp.findAll(line).toList()
      val words =
        line
          .replace(LineStamp, "")
          .replace(WordStamp, "")
          .replace(SingerMark, "")
          .replace(Regex("\\s+"), " ")
          .trim()
      // "Doja Cat:" on its own only announces who sings next.
      if (words.isEmpty() || words.last() in ":：") emptyList()
      else
        stamps.map {
          val (minutes, seconds, fraction) = it.destructured
          val millis = fraction.padEnd(3, '0').take(3).toLongOrNull() ?: 0
          LyricLine(minutes.toLong() * 60_000 + seconds.toLong() * 1000 + millis, words)
        }
    }
    .sortedBy { it.timeMs }
    .toList()

private fun String.lettersOnly() =
  Normalizer.normalize(lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

/** Whether both credits share an artist, however each site writes the rest of the list. */
fun sameArtist(first: String, second: String): Boolean {
  val names = { text: String ->
    text.split(ArtistSeparator).map { it.lettersOnly() }.filterTo(HashSet()) { it.isNotEmpty() }
  }
  return names(first).any { it in names(second) }
}

private val ArtistSeparator =
  Regex(",|&|;|/|\\bfeat\\.?|\\bft\\.?|\\by\\b|\\band\\b|\\bcon\\b", RegexOption.IGNORE_CASE)

object MusicRepository {
  private const val PROVIDER_TIMEOUT_MS = 12_000L
  private const val MAX_DURATION_DIFFERENCE = 5.0

  suspend fun search(query: String): List<Song> =
    withContext(Dispatchers.IO) {
      YouTube.search(query, YouTube.SearchFilter.FILTER_SONG)
        .getOrThrow()
        .items
        .filterIsInstance<SongItem>()
        .map { it.toSong() }
        .distinctBy { it.id }
    }

  /** Songs that go well after [song]. */
  suspend fun radio(song: Song): List<Song> =
    withContext(Dispatchers.IO) {
      YouTube.next(WatchEndpoint(videoId = song.id, playlistId = "RDAMVM${song.id}"))
        .getOrThrow()
        .items
        .map { it.toSong() }
        .filter { it.id != song.id }
    }

  /** LrcLib also returns other artists' songs of the same name, so the artist has to match. */
  private suspend fun lrcLibLyrics(song: Song): Result<String> =
    LrcLib.lyrics(song.artist, song.title).mapCatching { tracks ->
      tracks
        .filter { it.syncedLyrics != null && sameArtist(it.artistName, song.artist) }
        .map { it to abs(it.duration - (song.durationSeconds?.toDouble() ?: it.duration)) }
        .filter { (_, difference) -> difference <= MAX_DURATION_DIFFERENCE }
        .minByOrNull { (_, difference) -> difference }
        ?.first
        ?.syncedLyrics ?: error("no match")
    }

  /** Synced lyrics from the first provider that has them. */
  suspend fun lyrics(song: Song): List<LyricLine> =
    withContext(Dispatchers.IO) {
      val seconds = song.durationSeconds ?: -1
      val providers =
        listOf<suspend () -> Result<String>>(
          // First the one that looks up this exact recording instead of its name.
          { SimpMusicLyrics.getLyrics(song.id, seconds.coerceAtLeast(0)) },
          { lrcLibLyrics(song) },
          { YouLyPlus.getLyrics(song.title, song.artist, seconds, song.album, song.id) },
        )
      for (provider in providers) {
        val text = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) { provider().getOrNull() } ?: continue
        val lines = parseSyncedLyrics(text)
        if (lines.isNotEmpty()) return@withContext lines
      }
      emptyList()
    }
}
