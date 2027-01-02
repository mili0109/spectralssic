package spectralssic.desktop

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class Update(val version: String, val page: String)

/** Looks for a newer Windows release on GitHub. Nothing is downloaded: the user does that. */
object Updates {
  private const val RELEASES = "https://api.github.com/repos/mili0109/spectralssic/releases?per_page=30"
  private const val PAGE = "https://github.com/mili0109/spectralssic/releases/tag/"
  /** The same repository publishes the Android app with plain "v" tags. */
  private const val TAG = "pc-v"
  private val TIMEOUT = Duration.ofSeconds(10)
  private val json = Json { ignoreUnknownKeys = true }

  @Serializable
  private data class Release(
    @SerialName("tag_name") val tag: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
  )

  /** Set by the installed app; missing when it runs from the source code. */
  private val installedVersion: String? = System.getProperty("jpackage.app-version")

  suspend fun check(): Update? {
    val installed = installedVersion ?: return null
    return withContext(Dispatchers.IO) {
      runCatching {
          val request = HttpRequest.newBuilder(URI(RELEASES)).timeout(TIMEOUT).build()
          HttpClient.newBuilder().connectTimeout(TIMEOUT).build().use { client ->
            newest(client.send(request, HttpResponse.BodyHandlers.ofString()).body(), installed)
          }
        }
        .getOrNull()
    }
  }

  internal fun newest(releases: String, installed: String): Update? =
    json
      .decodeFromString<List<Release>>(releases)
      .filter { it.tag.startsWith(TAG) && !it.draft && !it.prerelease }
      .map { it.tag.removePrefix(TAG) }
      .filter { compareVersions(it, installed) > 0 }
      .maxWithOrNull(::compareVersions)
      ?.let { Update(it, PAGE + TAG + it) }

  internal fun compareVersions(first: String, second: String): Int {
    fun numbers(version: String) = version.split('.').map { it.toIntOrNull() ?: 0 }
    val a = numbers(first)
    val b = numbers(second)
    return (0 until maxOf(a.size, b.size))
      .map { (a.getOrElse(it) { 0 }).compareTo(b.getOrElse(it) { 0 }) }
      .firstOrNull { it != 0 } ?: 0
  }
}
