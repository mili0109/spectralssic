package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import echo.music.dsp.core.effects.SoundEffect
import echo.music.dsp.core.effects.SoundProcessor
import echo.music.dsp.core.effects.SoundStyle
import java.nio.ByteBuffer

/** Underwater, concert, vinyl... applied to one player. [style] can change while it sounds. */
@UnstableApi
class SoundEffectAudioProcessor : BaseAudioProcessor() {

  @Volatile var style = SoundStyle()

  private var processor: SoundProcessor? = null
  private var processorRate = 0
  private var samples = FloatArray(0)

  /** Stays in the chain even without an effect, so turning one on needs no restart. */
  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
    if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount <= 2) {
      inputAudioFormat
    } else AudioProcessor.AudioFormat.NOT_SET

  override fun queueInput(inputBuffer: ByteBuffer) {
    val size = inputBuffer.remaining()
    if (size == 0) return
    val output = replaceOutputBuffer(size)
    val current = style
    if (processor == null && current.effect == SoundEffect.NONE) {
      output.put(inputBuffer)
      output.flip()
      return
    }

    val rate = inputAudioFormat.sampleRate
    val effects =
      processor?.takeIf { processorRate == rate }
        ?: SoundProcessor(rate).also {
          processor = it
          processorRate = rate
        }
    val mono = inputAudioFormat.channelCount == 1
    val count = if (mono) size else size / 2
    if (samples.size < count) samples = FloatArray(count)
    for (i in 0 until count) {
      // The effects are stereo: a mono song goes in on both sides.
      samples[i] = if (mono && i % 2 == 1) samples[i - 1] else inputBuffer.getShort() / SHORT_RANGE
    }
    effects.process(samples, count, current)
    if (mono) {
      for (i in 0 until count step 2) output.putSample((samples[i] + samples[i + 1]) / 2)
    } else {
      for (i in 0 until count) output.putSample(samples[i])
    }
    output.flip()
  }

  private fun ByteBuffer.putSample(value: Float) {
    putShort((value * SHORT_RANGE).toInt().coerceIn(-32_768, 32_767).toShort())
  }

  override fun onReset() {
    processor = null
    samples = FloatArray(0)
  }

  private companion object {
    const val SHORT_RANGE = 32_768f
  }
}
