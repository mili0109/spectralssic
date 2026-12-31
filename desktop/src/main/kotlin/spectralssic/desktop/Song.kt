package spectralssic.desktop

import com.music.innertube.models.SongItem
import kotlinx.serialization.Serializable

@Serializable
data class Song(
  val id: String,
  val title: String,
  val artist: String,
  val album: String? = null,
  val durationSeconds: Int? = null,
  val thumbnail: String? = null,
)

fun SongItem.toSong() =
  Song(
    id = id,
    title = title,
    artist = artists.joinToString { it.name },
    album = album?.name,
    durationSeconds = duration,
    thumbnail = thumbnail,
  )

private val SizeSuffix = Regex("=w\\d+-h\\d+.*$")

/** Asks Google's image server for a cover of [size] pixels; other hosts keep their own size. */
fun String.coverSize(size: Int): String =
  if (contains("googleusercontent.com") || contains("ggpht.com")) {
    replace(SizeSuffix, "") + "=w$size-h$size-l90-rj"
  } else this

fun formatTime(ms: Long): String {
  val seconds = (ms / 1000).coerceAtLeast(0)
  val hours = seconds / 3600
  val minutes = seconds % 3600 / 60
  return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds % 60)
  else "%d:%02d".format(minutes, seconds % 60)
}
