package spectralssic.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SettingsData(
  val theme: ImmersiveTheme = ImmersiveTheme.ALBUM,
  val lyricsFocus: Boolean = false,
  val dimOthers: Boolean = false,
  val backdrop: Boolean = true,
  val clock: Boolean = true,
  val volume: Float = 0.8f,
  val recent: List<Song> = emptyList(),
  /** Newest first. */
  val liked: List<Song> = emptyList(),
)

/** What the app remembers between runs, in the user's AppData folder. */
class AppSettings(private val file: Path = defaultFile()) {
  private val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
  }

  var data by mutableStateOf(load())
    private set

  fun update(change: (SettingsData) -> SettingsData) {
    data = change(data)
  }

  fun addRecent(song: Song) = update {
    it.copy(recent = (listOf(song) + it.recent.filter { old -> old.id != song.id }).take(MAX_RECENT))
  }

  fun isLiked(song: Song) = data.liked.any { it.id == song.id }

  fun toggleLiked(song: Song) {
    val others = data.liked.filter { it.id != song.id }
    val liked = if (isLiked(song)) others else listOf(song) + others
    update { it.copy(liked = liked) }
  }

  /** Written aside and moved into place, so a crash can't leave half a file. */
  fun save() {
    try {
      Files.createDirectories(file.parent)
      val temporary = file.resolveSibling("${file.fileName}.tmp")
      temporary.writeText(json.encodeToString(data))
      Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
    } catch (e: java.io.IOException) {
      System.err.println("[settings] ${e.message}")
    }
  }

  private fun load(): SettingsData =
    runCatching { if (file.exists()) json.decodeFromString<SettingsData>(file.readText()) else null }
      .getOrNull() ?: SettingsData()

  private companion object {
    const val MAX_RECENT = 24

    fun defaultFile(): Path {
      val folder =
        System.getProperty("spectralssic.data")
          ?: System.getenv("APPDATA")?.let { "$it\\Spectralssic" }
          ?: "${System.getProperty("user.home")}/.spectralssic"
      return Path.of(folder, "settings.json")
    }
  }
}
