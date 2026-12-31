package echo.music.iad1tya.playback

import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.playback.mix.MixAddResult
import echo.music.iad1tya.playback.mix.MixEndAction
import echo.music.iad1tya.playback.mix.MixLayer
import echo.music.iad1tya.playback.mix.MixLayerStatus.ENDED
import echo.music.iad1tya.playback.mix.MixLayerStatus.FAILED
import echo.music.iad1tya.playback.mix.MixLayerStatus.READY
import echo.music.iad1tya.playback.mix.MixRules
import echo.music.iad1tya.playback.mix.MixState
import org.junit.Assert.assertEquals
import org.junit.Test

class MixRulesTest {
  private fun layer(id: String) =
    MixLayer(MediaMetadata(id = id, title = id, artists = emptyList(), duration = 60), 1f)

  @Test
  fun `queue waits for the longest song`() {
    assertEquals(MixEndAction.WAIT, MixRules.onSongEnded(true, listOf(ENDED, READY), false))
    assertEquals(MixEndAction.WAIT, MixRules.onSongEnded(false, listOf(ENDED, ENDED), false))
    assertEquals(MixEndAction.ADVANCE, MixRules.onSongEnded(true, listOf(ENDED, ENDED), false))
  }

  @Test
  fun `a failed song does not block the queue`() {
    assertEquals(MixEndAction.ADVANCE, MixRules.onSongEnded(true, listOf(FAILED), false))
    assertEquals(MixEndAction.ADVANCE, MixRules.onSongEnded(true, listOf(FAILED), true))
  }

  @Test
  fun `repeat one restarts the whole mix`() {
    assertEquals(MixEndAction.RESTART, MixRules.onSongEnded(true, listOf(ENDED), true))
  }

  @Test
  fun `no more than three songs and no duplicates`() {
    val one = MixState(mainId = "main", layers = listOf(layer("a")))
    val two = MixState(mainId = "main", layers = listOf(layer("a"), layer("b")))
    assertEquals(MixAddResult.ADDED, MixRules.checkAdd(one, "main", "b"))
    assertEquals(MixAddResult.FULL, MixRules.checkAdd(two, "main", "c"))
    assertEquals(MixAddResult.ALREADY_IN_MIX, MixRules.checkAdd(one, "main", "a"))
    assertEquals(MixAddResult.ALREADY_IN_MIX, MixRules.checkAdd(MixState(), "main", "main"))
    assertEquals(MixAddResult.NOTHING_PLAYING, MixRules.checkAdd(MixState(), null, "a"))
  }
}
