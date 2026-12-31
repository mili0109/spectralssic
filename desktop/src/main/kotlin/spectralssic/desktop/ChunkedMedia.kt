package spectralssic.desktop

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Request

/** The audio server refused the link, usually because it expired: a new one is needed. */
class StreamRefusedException(message: String) : IOException(message)

/**
 * A song file fetched in bounded ranges, since googlevideo refuses or throttles open-ended
 * requests. Whatever is read first is fetched first; the rest downloads ahead in the background.
 */
class ChunkedMedia(private val source: ResolvedStream) : Closeable {
  private val lock = Object()
  private val chunks = HashMap<Int, ByteArray>()
  private val loading = HashSet<Int>()
  @Volatile private var closed = false

  val length: Long

  init {
    val (first, total) = download(0)
    chunks[0] = first
    length = total ?: source.contentLength ?: first.size.toLong()
  }

  fun prefetch() {
    thread(isDaemon = true, name = "prefetch") {
      try {
        for (index in 0..((length - 1) / CHUNK_BYTES).toInt()) {
          if (closed) return@thread
          chunk(index)
        }
      } catch (_: IOException) {
        // The player asks again for what it needs, and reports the failure if it persists.
      }
    }
  }

  fun openStream(): InputStream = MediaStream()

  override fun close() {
    synchronized(lock) {
      closed = true
      lock.notifyAll()
    }
  }

  private fun chunk(index: Int): ByteArray {
    synchronized(lock) {
      while (true) {
        if (closed) throw IOException("closed")
        chunks[index]?.let {
          return it
        }
        if (loading.add(index)) break
        lock.wait()
      }
    }
    try {
      val data = download(index).first
      synchronized(lock) { chunks[index] = data }
      return data
    } finally {
      synchronized(lock) {
        loading.remove(index)
        lock.notifyAll()
      }
    }
  }

  private fun download(index: Int): Pair<ByteArray, Long?> {
    var failure: IOException? = null
    repeat(ATTEMPTS) { attempt ->
      if (closed) throw IOException("closed")
      try {
        return request(index)
      } catch (e: StreamRefusedException) {
        throw e
      } catch (e: IOException) {
        failure = e
        Thread.sleep(500L * (attempt + 1))
      }
    }
    throw failure!!
  }

  private fun request(index: Int): Pair<ByteArray, Long?> {
    val start = index.toLong() * CHUNK_BYTES
    val request = Request.Builder().url(source.url)
    source.headers.forEach { (name, value) -> request.header(name, value) }
    request.header("Range", "bytes=$start-${start + CHUNK_BYTES - 1}")
    return client.newCall(request.build()).execute().use { response ->
      if (response.code == 403 || response.code == 410) {
        throw StreamRefusedException("HTTP ${response.code}")
      }
      if (response.code != 206) throw IOException("HTTP ${response.code}")
      val total = response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
      response.body.bytes() to total
    }
  }

  /** Random access through mark/reset/skip, which is how FFmpegFrameGrabber seeks. */
  private inner class MediaStream : InputStream() {
    private var position = 0L
    private var marked = 0L

    override fun read(): Int {
      val one = ByteArray(1)
      return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(target: ByteArray, off: Int, len: Int): Int {
      if (len == 0) return 0
      if (position >= length) return -1
      val data = chunk((position / CHUNK_BYTES).toInt())
      val from = (position % CHUNK_BYTES).toInt()
      val count = minOf(len, data.size - from)
      if (count <= 0) return -1
      data.copyInto(target, off, from, from + count)
      position += count
      return count
    }

    override fun skip(n: Long): Long {
      val count = n.coerceIn(0, length - position)
      position += count
      return count
    }

    override fun available(): Int = (length - position).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    override fun markSupported() = true

    override fun mark(readlimit: Int) {
      marked = position
    }

    override fun reset() {
      position = marked
    }
  }

  private companion object {
    const val CHUNK_BYTES = 512 * 1024
    const val ATTEMPTS = 3
    val client =
      OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
  }
}
