package echo.music.dsp.core.effects

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 48_000

class SoundEffectsTest {
  private fun tone(hertz: Float, seconds: Float = 2f, level: Float = 0.3f) =
    FloatArray((RATE * seconds).toInt() * 2) {
      (sin(2 * PI * hertz * (it / 2) / RATE) * level).toFloat()
    }

  private fun play(samples: FloatArray, style: SoundStyle) =
    samples.copyOf().also { SoundProcessor(RATE).process(it, it.size, style) }

  /** Change of level in decibels, once the effect has settled. */
  private fun change(hertz: Float, style: SoundStyle): Double {
    val before = tone(hertz)
    val after = play(before, style)
    fun level(x: FloatArray) = sqrt(x.drop(RATE).sumOf { (it * it).toDouble() } / (x.size - RATE))
    return 20 * log10(level(after) / level(before))
  }

  private val effects = SoundEffect.entries - SoundEffect.NONE

  @Test
  fun normalLeavesTheSongUntouched() {
    val song = tone(440f)
    assertArrayEquals(song, play(song, SoundStyle()), 0f)
  }

  @Test
  fun muffledEffectsKeepBassAndRemoveTreble() {
    for (effect in listOf(SoundEffect.UNDERWATER, SoundEffect.NEXT_ROOM)) {
      val style = SoundStyle(effect, 1f)
      assertTrue("$effect", change(120f, style) > -6)
      assertTrue("$effect", change(4_000f, style) < -30)
    }
  }

  @Test
  fun radioKeepsOnlyTheMiddle() {
    val style = SoundStyle(SoundEffect.RADIO, 1f)
    val middle = change(1_200f, style)
    assertTrue(change(80f, style) < middle - 20)
    assertTrue(change(9_000f, style) < middle - 20)
  }

  @Test
  fun aroundMovesFromOneSideToTheOther() {
    val out = play(tone(300f, 10f), SoundStyle(SoundEffect.AROUND, 1f))
    fun balance(second: Float): Double {
      val from = (second * RATE).toInt() * 2
      val part = out.slice(from until from + RATE)
      fun power(side: Int) = part.filterIndexed { i, _ -> i % 2 == side }.sumOf { abs(it).toDouble() }
      return power(1) / power(0)
    }
    assertTrue(balance(2.3f) > 2)
    assertTrue(balance(7.3f) < 0.5)
  }

  @Test
  fun loudSongsNeverClip() {
    val loud = FloatArray(RATE * 4) { if (it / 2 % 200 < 100) 1f else -1f }
    for (effect in effects) for (intensity in listOf(0f, 0.5f, 1f)) {
      val out = play(loud, SoundStyle(effect, intensity))
      assertTrue("$effect $intensity", out.all { it.isFinite() && abs(it) <= 1f })
    }
  }

  @Test
  fun changingEffectDoesNotClick() {
    val song = tone(200f).copyOf(2048 * 80)
    // Vinyl and radio add their own noise, so only the others can be measured this way.
    val quiet = effects - SoundEffect.VINYL - SoundEffect.RADIO + SoundEffect.NONE
    for (from in quiet) for (to in quiet) {
      val out = song.copyOf()
      val processor = SoundProcessor(RATE)
      val block = FloatArray(2048)
      for (start in 0..out.size - block.size step block.size) {
        out.copyInto(block, 0, start, start + block.size)
        val style = if (start < out.size / 2) SoundStyle(from, 0.3f) else SoundStyle(to, 1f)
        processor.process(block, block.size, style)
        block.copyInto(out, start)
      }
      val jump = (2 until out.size).maxOf { abs(out[it] - out[it - 2]) }
      assertTrue("$from -> $to: $jump", jump < 0.05f)
    }
  }
}
