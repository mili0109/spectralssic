package spectralssic.desktop

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Pointer
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/**
 * The play, next and previous keys of keyboards and headphones, also with the window hidden.
 * Windows gives each key to a single program; if another one already has it, it stays there.
 */
object MediaKeys {
  private const val WM_HOTKEY = 0x0312
  private const val MESSAGE_BYTES = 48L
  /** Where the 64-bit MSG structure keeps the message and the id of the key. */
  private const val MESSAGE_OFFSET = 8L
  private const val ID_OFFSET = 16L
  private const val MOD_NOREPEAT = 0x4000

  private const val NEXT = 0xB0
  private const val PREVIOUS = 0xB1
  private const val PLAY_PAUSE = 0xB3

  private var started = false

  fun start(onPlayPause: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit) {
    if (started) return
    started = true
    thread(isDaemon = true, name = "media-keys") {
      try {
        listen(mapOf(PLAY_PAUSE to onPlayPause, NEXT to onNext, PREVIOUS to onPrevious))
      } catch (e: Throwable) {
        System.err.println("[media-keys] ${e.message}")
      }
    }
  }

  /** Windows sends the keys to the thread that asked for them. */
  private fun listen(actions: Map<Int, () -> Unit>) {
    val register = Function.getFunction("user32", "RegisterHotKey")
    val taken = actions.keys.filter { register.invokeInt(arrayOf(Pointer.NULL, it, MOD_NOREPEAT, it)) == 0 }
    if (taken.isNotEmpty()) System.err.println("[media-keys] used by another program: $taken")
    if (taken.size == actions.size) return
    val next = Function.getFunction("user32", "GetMessageW")
    val message = Memory(MESSAGE_BYTES)
    while (next.invokeInt(arrayOf(message, Pointer.NULL, 0, 0)) > 0) {
      if (message.getInt(MESSAGE_OFFSET) != WM_HOTKEY) continue
      actions[message.getLong(ID_OFFSET).toInt()]?.let { SwingUtilities.invokeLater(it) }
    }
  }
}
