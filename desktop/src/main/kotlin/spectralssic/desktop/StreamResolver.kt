package spectralssic.desktop

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.models.YouTubeLocale
import com.music.innertube.YouTube
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json

class ResolvedStream(
  val url: String,
  val headers: Map<String, String>,
  val mimeType: String,
  val bitrate: Int?,
  val contentLength: Long?,
  /** The exact client that gave the link, to skip it if the server refuses it. */
  val profileId: String,
)

/** Desktop twin of the Android app's InnerTubeXResolver, without its WebView token provider. */
object StreamResolver {
  private const val CACHE_MS = 60 * 60 * 1000L
  private const val PLAYER_CONFIG_URL =
    "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"

  private val http =
    HttpClient(OkHttp) {
      install(ContentNegotiation) {
        json(
          Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
          }
        )
      }
      install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 20_000
      }
      expectSuccess = false
    }

  private val logger = InnerTubeLogger { event ->
    if (event.level != InnerTubeLogLevel.DEBUG && event.level != InnerTubeLogLevel.INFO) {
      System.err.println("[stream] ${event.tag}: ${event.message}")
    }
  }

  private val repository =
    object : PlayerConfigRepository {
      override val enabled = true
      override val sourceUrl = PLAYER_CONFIG_URL
      override val defaultSourceUrl = PLAYER_CONFIG_URL
      override var cachedJson = ""
      override var cachedAtMs = 0L
      override var cachedSourceUrl = ""
      override var cachedEtag = ""
    }

  private val noTokens =
    object : TokenProvider {
      override val capabilities =
        TokenProviderCapabilities(providers = emptySet(), usesWebView = false)

      override suspend fun getPoToken(
        videoId: String,
        visitorData: String,
        cookie: String?,
      ): PoTokenResult? = null

      override suspend fun close() {}
    }

  private val innerTube = InnerTube(http, logger = logger)
  private val configStore = RemotePlayerConfigStore(http, repository, logger)
  private val extractor =
    InnerTubeExtractor(
      configParser = YtConfigParserImpl(http, innerTube, configStore, logger),
      cipherService = YouTubeCipherService(http, configStore, logger),
      innerTube = innerTube,
      tokenProvider = noTokens,
      logger = logger,
    )

  /** Links last about six hours; keeping them lets the next song be looked up ahead of time. */
  private val cache = ConcurrentHashMap<String, Pair<ResolvedStream, Long>>()

  suspend fun resolve(videoId: String, refusedBy: Set<String> = emptySet()): ResolvedStream? {
    cache[videoId]?.let { (stream, at) ->
      if (System.currentTimeMillis() - at < CACHE_MS && stream.profileId !in refusedBy) return stream
    }
    if (YouTube.visitorData == null) {
      YouTube.visitorData().onSuccess { YouTube.visitorData = it }
    }
    innerTube.visitorData = YouTube.visitorData
    innerTube.locale = YouTubeLocale(gl = "US", hl = "en")
    val stream =
      extractor.extract(
        videoId = videoId,
        hints =
          ContentHints()
            .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true),
        excludedClients = refusedBy,
        audioQuality = AudioQuality.AUTO,
        clientPlaybackNonce = generateClientPlaybackNonce(),
      ) ?: return null
    return ResolvedStream(
      url = stream.audioUrl,
      headers = stream.headers,
      mimeType = stream.mimeType.orEmpty(),
      bitrate = stream.bitrate,
      contentLength = stream.contentLengthBytes,
      profileId = stream.profileId,
      )
      .also { cache[videoId] = it to System.currentTimeMillis() }
  }

  fun forget(videoId: String) {
    cache.remove(videoId)
  }
}
