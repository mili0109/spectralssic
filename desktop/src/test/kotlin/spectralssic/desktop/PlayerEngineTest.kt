package spectralssic.desktop

import echo.music.dsp.core.effects.SoundEffect
import echo.music.dsp.core.effects.SoundStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeTrack(override val song: Song, override var paused: Boolean, override var volume: Float) :
  PlayableTrack {
  override var status = TrackStatus.READY
  override var positionMs = 1L
  override var durationMs = 100_000L
  override var sound = SoundStyle()
  var released = false

  override fun seekTo(ms: Long) {
    positionMs = ms
    status = TrackStatus.READY
  }

  override fun release() {
    released = true
  }
}

class PlayerEngineTest {
  /** Never runs anything: the tests call tick() themselves. */
  private object Idle : CoroutineDispatcher() {
    override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = Unit
  }

  private val tracks = mutableListOf<FakeTrack>()
  private val engine =
    PlayerEngine(
      scope = CoroutineScope(Job() + Idle),
      newTrack = { song, paused, volume -> FakeTrack(song, paused, volume).also { tracks += it } },
      loadRadio = { awaitCancellation() },
      prepare = {},
    )

  private fun song(id: String) = Song(id, "Song $id", "Artist")

  private fun track(id: String) = tracks.last { it.song.id == id }

  private fun playTwo() {
    engine.playWithRadio(song("a"))
    engine.addToQueue(song("b"))
  }

  @Test
  fun queueWaitsForTheLongestMixedSong() {
    playTwo()
    engine.addToMix(song("x"))
    track("a").status = TrackStatus.ENDED
    engine.tick()
    assertEquals("a", engine.current?.id)
    assertTrue(engine.isPlaying)
    track("x").status = TrackStatus.ENDED
    engine.tick()
    assertEquals("b", engine.current?.id)
    assertTrue(engine.layers.isEmpty())
    assertTrue(track("x").released)
  }

  @Test
  fun failedLayerDoesNotHoldTheQueue() {
    playTwo()
    engine.addToMix(song("x"))
    track("x").status = TrackStatus.FAILED
    track("a").status = TrackStatus.ENDED
    engine.tick()
    assertEquals("b", engine.current?.id)
  }

  @Test
  fun mixIsLimitedToThreeDifferentSongs() {
    playTwo()
    engine.addToMix(song("a"))
    assertEquals(0, engine.layers.size)
    engine.addToMix(song("x"))
    engine.addToMix(song("x"))
    engine.addToMix(song("y"))
    engine.addToMix(song("z"))
    assertEquals(listOf("x", "y"), engine.layers.map { it.song.id })
  }

  @Test
  fun pauseAndVolumesReachEverySong() {
    playTwo()
    engine.addToMix(song("x"))
    engine.togglePlay()
    assertTrue(track("a").paused && track("x").paused)
    val before = track("a").volume
    engine.changeLayerVolume("x", 0f)
    assertEquals(0f, track("x").volume, 0f)
    assertEquals(before, track("a").volume, 0f)
    engine.changeMasterVolume(0f)
    assertEquals(0f, track("a").volume, 0f)
  }

  @Test
  fun eachSongHasItsOwnEffect() {
    val water = SoundStyle(SoundEffect.UNDERWATER, 0.5f)
    val vinyl = SoundStyle(SoundEffect.VINYL, 1f)
    playTwo()
    engine.addToMix(song("x"))
    engine.changeSound(null, water)
    engine.changeSound("x", vinyl)
    assertEquals(water, track("a").sound)
    assertEquals(vinyl, track("x").sound)
    assertEquals(vinyl, engine.layers.single().sound)

    engine.next()
    assertEquals(water, track("b").sound)
    engine.addToMix(song("x"))
    assertEquals(SoundEffect.NONE, engine.layers.single().sound.effect)
  }

  @Test
  fun aListPlaysInOrderFromTheChosenSong() {
    playTwo()
    engine.playList(listOf("1", "2", "3").map(::song), 1)
    assertEquals("2", engine.current?.id)
    track("2").status = TrackStatus.ENDED
    engine.tick()
    assertEquals("3", engine.current?.id)
  }

  @Test
  fun repeatOneRestartsTheWholeMix() {
    playTwo()
    engine.addToMix(song("x"))
    engine.cycleRepeat()
    engine.cycleRepeat()
    assertEquals(RepeatMode.ONE, engine.repeat)
    track("a").status = TrackStatus.ENDED
    track("x").status = TrackStatus.ENDED
    engine.tick()
    assertEquals("a", engine.current?.id)
    assertEquals(TrackStatus.READY, track("a").status)
    assertEquals(TrackStatus.READY, track("x").status)
  }

  @Test
  fun stopsAfterTheLastSongAndAfterRepeatedFailures() {
    engine.playWithRadio(song("a"))
    track("a").status = TrackStatus.ENDED
    engine.tick()
    assertFalse(engine.isPlaying)

    engine.playWithRadio(song("1"))
    listOf("4", "3", "2").forEach { engine.addToQueue(song(it)) }
    repeat(6) {
      tracks.last().status = TrackStatus.FAILED
      engine.tick()
    }
    assertFalse(engine.isPlaying)
    assertEquals("3", engine.current?.id)
  }

  @Test
  fun lyricsOfAnotherArtistAreRejected() {
    assertTrue(sameArtist("Beyoncé feat. JAY-Z", "Jay Z, Beyonce"))
    assertTrue(sameArtist("Sabrina Carpenter", "sabrina carpenter"))
    assertFalse(sameArtist("Sabrina Carpenter", "The Smiths"))
    assertFalse(sameArtist("Shontelle", "Sabrina Carpenter"))
  }

  @Test
  fun parsesSyncedLyrics() {
    val lines = parseSyncedLyrics("[ar:X]\n[00:12.5][01:02.345]Hola <00:12.60>mundo\n[00:01.00]\nsin tiempo")
    assertEquals(listOf(12_500L, 62_345L), lines.map { it.timeMs })
    assertEquals("Hola mundo", lines.first().text)
    assertTrue(parseSyncedLyrics("solo texto").isEmpty())
    val marked = parseSyncedLyrics("[00:01.00]v1:Doja Cat：\n[00:02.00]v1: We hug\n[00:03.00]bg:Oh")
    assertEquals(listOf("We hug", "Oh"), marked.map { it.text })
  }
}
