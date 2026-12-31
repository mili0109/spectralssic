package spectralssic.desktop

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

const val DEFAULT_INTENSITY = 0.7f

enum class SoundEffect(val label: String, val description: String) {
  NONE("Normal", "La canción tal como es"),
  UNDERWATER("Bajo el agua", "Apagado y con vaivén"),
  NEXT_ROOM("Otra habitación", "Detrás de una pared"),
  CONCERT("Concierto", "Eco de sala grande"),
  AROUND("Audio 8D", "Gira a tu alrededor, con auriculares"),
  RADIO("Radio antigua", "Metálico y con ruido"),
  VINYL("Vinilo", "Cálido y con chasquidos"),
}

/** The effect of one song. At intensity 0 every effect is close to the untouched song. */
data class SoundStyle(
  val effect: SoundEffect = SoundEffect.NONE,
  val intensity: Float = DEFAULT_INTENSITY,
)

/**
 * Applies a [SoundStyle] to a song while it plays. Changes fade through the untouched sound, so
 * neither picking another effect nor moving the intensity clicks.
 */
class SoundProcessor(private val sampleRate: Int) {
  private var effect = SoundEffect.NONE
  private var unit: EffectUnit? = null
  private var wet = 0f
  private var amount = 0f
  private var frame = 0
  private var started = false
  private val fadeStep = 1f / (sampleRate * FADE_SECONDS)

  /** [samples] are interleaved stereo in -1..1 and are changed in place. */
  fun process(samples: FloatArray, count: Int, style: SoundStyle) {
    if (!started) {
      started = true
      switchTo(style)
      wet = 1f
    }
    if (unit == null && style.effect == SoundEffect.NONE) return
    for (i in 0 until count - 1 step 2) {
      if (effect != style.effect && (unit == null || wet == 0f)) switchTo(style)
      val active = unit ?: return
      if (frame++ % TUNE_EVERY == 0) {
        amount += (style.intensity.coerceIn(0f, 1f) - amount) * 0.05f
        active.tune(amount)
      }
      wet = (wet + if (effect == style.effect) fadeStep else -fadeStep).coerceIn(0f, 1f)
      active.process(samples[i], samples[i + 1])
      samples[i] += (softLimit(active.left) - samples[i]) * wet
      samples[i + 1] += (softLimit(active.right) - samples[i + 1]) * wet
    }
  }

  private fun switchTo(style: SoundStyle) {
    effect = style.effect
    amount = style.intensity.coerceIn(0f, 1f)
    wet = 0f
    unit =
      when (effect) {
        SoundEffect.NONE -> null
        SoundEffect.UNDERWATER -> Underwater(sampleRate)
        SoundEffect.NEXT_ROOM -> NextRoom(sampleRate)
        SoundEffect.CONCERT -> Concert(sampleRate)
        SoundEffect.AROUND -> Around(sampleRate)
        SoundEffect.RADIO -> OldRadio(sampleRate)
        SoundEffect.VINYL -> Vinyl(sampleRate)
      }
    unit?.tune(amount)
  }

  private companion object {
    const val FADE_SECONDS = 0.04f
    const val TUNE_EVERY = 32
  }
}

/** Rounds peaks off instead of cutting them, which would crackle. */
private fun softLimit(x: Float): Float {
  val size = abs(x)
  if (size <= LIMIT_FROM) return x
  val rounded = LIMIT_FROM + (1 - LIMIT_FROM) * tanh((size - LIMIT_FROM) / (1 - LIMIT_FROM))
  return if (x < 0) -rounded else rounded
}

private const val LIMIT_FROM = 0.8f

/** From [start] to [end] in even musical steps. */
private fun sweep(start: Float, end: Float, amount: Float) = start * (end / start).pow(amount)

private abstract class EffectUnit(protected val sampleRate: Int) {
  var left = 0f
    protected set

  var right = 0f
    protected set

  /** Called often, so everything that follows the intensity or moves slowly is set here. */
  abstract fun tune(amount: Float)

  abstract fun process(l: Float, r: Float)
}

private class Underwater(rate: Int) : EffectUnit(rate) {
  private val first = StereoFilter(rate)
  private val second = StereoFilter(rate)
  private val sway = Wobble(rate)
  private val drift = Oscillator(rate, 0.23f)
  private val room = Reverb(rate, size = 0.72f, damping = 0.7f)
  private var depth = 0f
  private var echo = 0f
  private var gain = 1f

  override fun tune(amount: Float) {
    val cutoff = sweep(18_000f, 380f, amount) * (1 + 0.3f * amount * drift.value)
    first.lowPass(cutoff, 0.54f)
    second.lowPass(cutoff, 1.3f)
    depth = 0.0028f * amount
    echo = 0.25f * amount
    // Bass-heavy songs would hit the limiter, whose distortion spoils the muffled sound.
    gain = 1 - 0.3f * amount
  }

  override fun process(l: Float, r: Float) {
    drift.advance()
    sway.process(l, r, 0.35f, depth)
    val a = second.left(first.left(sway.left)) * gain
    val b = second.right(first.right(sway.right)) * gain
    room.process(a, b)
    left = a + room.left * echo
    right = b + room.right * echo
  }
}

private class NextRoom(rate: Int) : EffectUnit(rate) {
  private val first = StereoFilter(rate)
  private val second = StereoFilter(rate)
  private val bass = StereoFilter(rate)
  private val room = Reverb(rate, size = 0.6f, damping = 0.6f)
  private var narrow = 0f
  private var echo = 0f
  private var gain = 1f

  override fun tune(amount: Float) {
    val cutoff = sweep(18_000f, 480f, amount)
    first.lowPass(cutoff, 0.54f)
    second.lowPass(cutoff, 0.8f)
    bass.lowShelf(140f, 5f * amount)
    narrow = 0.85f * amount
    echo = 0.35f * amount
    gain = 1 - 0.45f * amount
  }

  override fun process(l: Float, r: Float) {
    val middle = (l + r) / 2
    val a = bass.left(second.left(first.left(l + (middle - l) * narrow))) * gain
    val b = bass.right(second.right(first.right(r + (middle - r) * narrow))) * gain
    room.process(a, b)
    left = a + room.left * echo
    right = b + room.right * echo
  }
}

private class Concert(rate: Int) : EffectUnit(rate) {
  private val hall = Reverb(rate, size = 0.88f, damping = 0.35f)
  private val before = Array(2) { DelayLine(rate / 10) }
  private val distance = rate * 0.028f
  // Without this the bass piles up in the echo and everything turns to mud.
  private val clean = StereoFilter(rate).apply { highPass(180f, 0.7f) }
  private var dry = 1f
  private var echo = 0f

  override fun tune(amount: Float) {
    dry = 1 - 0.4f * amount
    echo = 0.6f * amount
  }

  override fun process(l: Float, r: Float) {
    before[0].write(clean.left(l))
    before[1].write(clean.right(r))
    hall.process(before[0].read(distance), before[1].read(distance))
    left = l * dry + hall.left * echo
    right = r * dry + hall.right * echo
  }
}

private class Around(rate: Int) : EffectUnit(rate) {
  private val turn = Oscillator(rate, 0.1f)
  private val ears = DelayLine(rate / 100)
  private val behind = StereoFilter(rate)
  private val room = Reverb(rate, size = 0.65f, damping = 0.5f)
  private var amount = 0f
  private var gainLeft = 1f
  private var gainRight = 1f
  private var lateLeft = 0f
  private var lateRight = 0f

  override fun tune(amount: Float) {
    this.amount = amount
    val side = turn.value * amount
    val angle = (side * 0.92f + 1) * PI.toFloat() / 4
    val level = sqrt(2f) * (1 - 0.2f * amount)
    gainLeft = cos(angle) * level
    gainRight = sin(angle) * level
    // Sound reaches the far ear a little later; that is what places it outside the head.
    lateLeft = side.coerceAtLeast(0f) * EAR_SECONDS * sampleRate
    lateRight = (-side).coerceAtLeast(0f) * EAR_SECONDS * sampleRate
    // Half of the turn happens behind the listener, where highs are duller.
    val back = (-turn.quarterAhead).coerceAtLeast(0f) * amount
    behind.lowPass(sweep(18_000f, 4_500f, back), 0.6f)
  }

  override fun process(l: Float, r: Float) {
    turn.advance()
    ears.write((l + r) / 2)
    val a = l + (ears.read(1 + lateLeft) - l) * amount
    val b = r + (ears.read(1 + lateRight) - r) * amount
    room.process(l, r)
    left = behind.left(a * gainLeft) + room.left * 0.22f * amount
    right = behind.right(b * gainRight) + room.right * 0.22f * amount
  }

  private companion object {
    const val EAR_SECONDS = 0.00065f
  }
}

private class OldRadio(rate: Int) : EffectUnit(rate) {
  private val lowCut = StereoFilter(rate)
  private val secondLowCut = StereoFilter(rate)
  private val highCut = StereoFilter(rate)
  private val secondHighCut = StereoFilter(rate)
  private val horn = StereoFilter(rate)
  private val fading = Oscillator(rate, 0.17f)
  private val hiss = StereoFilter(rate).apply { lowPass(3_500f, 0.7f) }
  private val random = Random(7)
  private var amount = 0f
  private var drive = 1f
  private var gain = 1f

  override fun tune(amount: Float) {
    this.amount = amount
    val low = sweep(20f, 420f, amount)
    val high = sweep(18_000f, 2_900f, amount)
    lowCut.highPass(low, 0.7f)
    secondLowCut.highPass(low, 0.7f)
    highCut.lowPass(high, 0.7f)
    secondHighCut.lowPass(high, 0.7f)
    horn.peak(1_500f, 6f * amount, 0.9f)
    drive = 1 + 3f * amount
    gain = (1 + 0.15f * amount) * (1 + 0.08f * amount * fading.value)
  }

  override fun process(l: Float, r: Float) {
    fading.advance()
    val middle = (l + r) / 2
    left = voice(l + (middle - l) * amount, true)
    right = voice(r + (middle - r) * amount, false)
    val noise = hiss.left(random.nextFloat() * 2 - 1) * 0.02f * amount
    left += noise
    right += noise
  }

  private fun voice(x: Float, isLeft: Boolean): Float {
    fun StereoFilter.run(value: Float) = if (isLeft) left(value) else right(value)
    val narrow = horn.run(secondLowCut.run(lowCut.run(x)))
    val driven = narrow + (tanh(narrow * drive) / drive.pow(0.6f) - narrow) * amount
    return secondHighCut.run(highCut.run(driven)) * gain
  }
}

private class Vinyl(rate: Int) : EffectUnit(rate) {
  // 0.55 turns per second is a record at 33 rpm.
  private val wow = Wobble(rate)
  private val warmth = StereoFilter(rate)
  private val highs = StereoFilter(rate)
  private val dust = StereoFilter(rate).apply { bandPass(2_600f, 0.8f) }
  private val hiss = StereoFilter(rate).apply { lowPass(5_000f, 0.7f) }
  private val random = Random(33)
  private var amount = 0f
  private var pop = 0f
  private var popSide = 0.5f

  override fun tune(amount: Float) {
    this.amount = amount
    warmth.lowShelf(220f, 3.5f * amount)
    highs.lowPass(sweep(19_000f, 5_500f, amount), 0.6f)
  }

  override fun process(l: Float, r: Float) {
    wow.process(l, r, 0.55f, 0.0011f * amount)
    val a = highs.left(warmth.left(wow.left))
    val b = highs.right(warmth.right(wow.right))
    if (random.nextFloat() < POPS_PER_SECOND / sampleRate) {
      // Mostly tiny specks of dust, now and then a clear pop.
      pop = random.nextFloat().pow(3) * 0.9f + 0.08f
      if (random.nextBoolean()) pop = -pop
      popSide = random.nextFloat()
    }
    pop *= 0.985f
    val specks = pop * amount
    val air = hiss.left(random.nextFloat() * 2 - 1) * 0.006f * amount
    left = warm(a) + dust.left(specks * (1 - popSide * 0.7f)) + air
    right = warm(b) + dust.right(specks * (0.3f + popSide * 0.7f)) + air
  }

  private fun warm(x: Float) = x + (tanh(x * 1.4f) / 1.45f - x) * amount

  private companion object {
    const val POPS_PER_SECOND = 9f
  }
}

/** A slow back and forth in -1..1. */
private class Oscillator(rate: Int, hertz: Float) {
  private val step = 2 * PI * hertz / rate
  private var phase = 0.0
  val value: Float
    get() = sin(phase).toFloat()

  val quarterAhead: Float
    get() = cos(phase).toFloat()

  fun advance() {
    phase += step
    if (phase > 2 * PI) phase -= 2 * PI
  }
}

private class DelayLine(size: Int) {
  private val data = FloatArray(size + 2)
  private var at = 0

  fun write(x: Float) {
    at = if (at + 1 == data.size) 0 else at + 1
    data[at] = x
  }

  /** The sound of [ago] samples before the last one written. */
  fun read(ago: Float): Float {
    val whole = ago.toInt()
    val rest = ago - whole
    return data[wrap(at - whole)] * (1 - rest) + data[wrap(at - whole - 1)] * rest
  }

  private fun wrap(i: Int) = if (i < 0) i + data.size else i
}

/** Bends the pitch up and down by playing from a point that keeps moving. */
private class Wobble(private val rate: Int) {
  private val lines = Array(2) { DelayLine(rate / 50) }
  private var phase = 0.0
  var left = 0f
    private set

  var right = 0f
    private set

  fun process(l: Float, r: Float, hertz: Float, depthSeconds: Float) {
    phase += 2 * PI * hertz / rate
    if (phase > 2 * PI) phase -= 2 * PI
    val ago = 1 + depthSeconds * rate * (1 + sin(phase).toFloat())
    lines[0].write(l)
    lines[1].write(r)
    left = lines[0].read(ago)
    right = lines[1].read(ago)
  }
}

/** Second-order filter with the same shape for both sides (RBJ cookbook formulas). */
private class StereoFilter(private val rate: Int) {
  private var b0 = 1.0
  private var b1 = 0.0
  private var b2 = 0.0
  private var a1 = 0.0
  private var a2 = 0.0
  private val state = DoubleArray(4)

  fun left(x: Float) = run(x, 0)

  fun right(x: Float) = run(x, 2)

  private fun run(x: Float, at: Int): Float {
    val y = b0 * x + state[at]
    state[at] = flush(b1 * x - a1 * y + state[at + 1])
    state[at + 1] = flush(b2 * x - a2 * y)
    return y.toFloat()
  }

  fun lowPass(hertz: Float, q: Float) = design(hertz, q) { c, alpha ->
    set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
  }

  fun highPass(hertz: Float, q: Float) = design(hertz, q) { c, alpha ->
    set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
  }

  fun bandPass(hertz: Float, q: Float) = design(hertz, q) { c, alpha ->
    set(alpha, 0.0, -alpha, 1 + alpha, -2 * c, 1 - alpha)
  }

  fun peak(hertz: Float, decibels: Float, q: Float) = design(hertz, q) { c, alpha ->
    val a = 10.0.pow(decibels / 40.0)
    set(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a)
  }

  fun lowShelf(hertz: Float, decibels: Float) = design(hertz, 0.707f) { c, alpha ->
    val a = 10.0.pow(decibels / 40.0)
    val root = 2 * sqrt(a) * alpha
    set(
      a * ((a + 1) - (a - 1) * c + root),
      2 * a * ((a - 1) - (a + 1) * c),
      a * ((a + 1) - (a - 1) * c - root),
      (a + 1) + (a - 1) * c + root,
      -2 * ((a - 1) + (a + 1) * c),
      (a + 1) + (a - 1) * c - root,
    )
  }

  private inline fun design(hertz: Float, q: Float, build: (Double, Double) -> Unit) {
    val w = 2 * PI * hertz.coerceIn(10f, rate * 0.45f) / rate
    build(cos(w), sin(w) / (2 * q))
  }

  private fun set(n0: Double, n1: Double, n2: Double, d0: Double, d1: Double, d2: Double) {
    b0 = n0 / d0
    b1 = n1 / d0
    b2 = n2 / d0
    a1 = d1 / d0
    a2 = d2 / d0
  }
}

/** Freeverb: eight echoes in parallel, blurred by four more in a row, slightly apart per side. */
private class Reverb(rate: Int, private val size: Float, private val damping: Float) {
  private class Ring(length: Int) {
    val data = FloatArray(length)
    var at = 0
    var low = 0f

    fun next() {
      if (++at == data.size) at = 0
    }
  }

  private val scale = rate / 44_100f
  private val combs = Array(2) { side -> rings(COMBS, side) }
  private val blurs = Array(2) { side -> rings(BLURS, side) }
  var left = 0f
    private set

  var right = 0f
    private set

  private fun rings(lengths: IntArray, side: Int) =
    Array(lengths.size) { Ring(((lengths[it] + side * SPREAD) * scale).toInt()) }

  fun process(l: Float, r: Float) {
    val input = (l + r) * INPUT_GAIN
    left = side(input, 0)
    right = side(input, 1)
  }

  private fun side(input: Float, side: Int): Float {
    var sum = 0f
    for (ring in combs[side]) {
      val out = ring.data[ring.at]
      ring.low = flush(out + (ring.low - out) * damping)
      ring.data[ring.at] = input + ring.low * size
      ring.next()
      sum += out
    }
    for (ring in blurs[side]) {
      val held = ring.data[ring.at]
      ring.data[ring.at] = flush(sum + held * 0.5f)
      ring.next()
      sum = held - sum
    }
    return sum
  }

  private companion object {
    const val INPUT_GAIN = 0.03f
    const val SPREAD = 23
    val COMBS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    val BLURS = intArrayOf(556, 441, 341, 225)
  }
}

/** Numbers this small are silence, but the processor handles them very slowly. */
private fun flush(x: Double) = if (abs(x) < 1e-20) 0.0 else x

private fun flush(x: Float) = if (abs(x) < 1e-20f) 0f else x
