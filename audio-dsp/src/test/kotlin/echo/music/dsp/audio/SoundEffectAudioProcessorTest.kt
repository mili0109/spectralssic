package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import echo.music.dsp.core.effects.SoundEffect
import echo.music.dsp.core.effects.SoundStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class SoundEffectAudioProcessorTest {
  private val processor = SoundEffectAudioProcessor()

  private fun configure(channels: Int) {
    processor.configure(AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
    @Suppress("DEPRECATION") processor.flush()
  }

  private fun treble(channels: Int) =
    ShortArray(48_000 * channels) { (sin(2 * PI * 6_000 * (it / channels) / 48_000) * 9_000).toInt().toShort() }

  private fun play(samples: ShortArray): ShortArray {
    val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
    input.asShortBuffer().put(samples)
    processor.queueInput(input)
    assertFalse(input.hasRemaining())
    val output = processor.output
    return ShortArray(output.remaining() / 2) { output.getShort() }
  }

  @Test
  fun withoutEffectNothingChanges() {
    configure(2)
    val song = treble(2)
    assertArrayEquals(song, play(song))
  }

  @Test
  fun underwaterMutesTrebleInStereoAndMono() {
    for (channels in 1..2) {
      configure(channels)
      processor.style = SoundStyle(SoundEffect.UNDERWATER, 1f)
      val out = play(treble(channels))
      assertTrue(out.size == 48_000 * channels)
      assertTrue(out.drop(out.size / 2).all { abs(it.toInt()) < 50 })
    }
  }

  @Test
  fun unsupportedFormatsAreLeftAlone() {
    processor.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
    assertFalse(processor.isActive)
  }
}
