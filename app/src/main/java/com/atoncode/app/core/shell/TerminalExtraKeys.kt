package com.atoncode.app.core.shell

/**
 * A key on the extra-keys bar shown above the soft keyboard.
 *
 * A terminal on a phone has no Ctrl, Alt, Tab or arrow keys, which makes bash
 * editing and `vim` unusable. `CTRL`/`ALT` are "one-shot" modifiers here: tap to
 * arm, tap a key, and the next byte sequence carries the modifier.
 */
data class TerminalKey(
    val label: String,
    val bytes: String,
    val isModifier: Boolean = false,
    val modifier: KeyModifier = KeyModifier.NONE
) {
    /**
     * What actually goes to the guest. A control key is the letter's ASCII code
     * minus 0x40 (`Ctrl-C` = 0x03); Alt is the ESC prefix, exactly what an xterm
     * sends for `Alt-<key>`.
     */
    fun resolve(ctrlArmed: Boolean, altArmed: Boolean): String {
        if (isModifier) return ""
        if (bytes.length != 1) {
            // Named keys (Tab, Enter, arrows) are already complete sequences;
            // Alt-something is still useful, Ctrl-something is not.
            return if (altArmed) "\u001B$bytes" else bytes
        }
        val char = bytes[0]
        return when {
            ctrlArmed && char.uppercaseChar() in 'A'..'Z' ->
                ((char.uppercaseChar() - 'A') + 1).code.toChar().toString()
            ctrlArmed && char == ' ' -> "\u0000"
            altArmed -> "\u001B$char"
            else -> bytes
        }
    }
}

enum class KeyModifier { NONE, CTRL, ALT }

/**
 * Layout logic for the extra-keys row.
 *
 * Kept separate from Compose so the behaviour (modifiers disarming after one
 * key, Ctrl+letter mapping) can be unit tested without a device.
 */
object TerminalExtraKeys {

    val CONTROL_KEYS: List<TerminalKey> = listOf(
        TerminalKey("CTRL", "", isModifier = true, modifier = KeyModifier.CTRL),
        TerminalKey("ALT", "", isModifier = true, modifier = KeyModifier.ALT),
        TerminalKey("ESC", "\u001B"),
        TerminalKey("TAB", "\t"),
        TerminalKey("/", "/"),
        TerminalKey("-", "-"),
        TerminalKey("|", "|"),
        TerminalKey("UP", "\u001B[A"),
        TerminalKey("DOWN", "\u001B[B"),
        TerminalKey("LEFT", "\u001B[D"),
        TerminalKey("RIGHT", "\u001B[C"),
        TerminalKey("HOME", "\u001B[H"),
        TerminalKey("END", "\u001B[F")
    )

    /** Letters offered while a modifier is armed. */
    val LETTER_KEYS: List<TerminalKey> = ('a'..'z').map { TerminalKey(it.uppercase().toString(), it.toString()) }

    /**
     * What the row shows given the current modifier state. When a modifier is
     * armed the letter strip replaces the navigation keys, which keeps the row
     * to one line on a narrow phone screen.
     */
    fun visibleKeys(ctrlArmed: Boolean, altArmed: Boolean): List<TerminalKey> =
        if (ctrlArmed || altArmed) LETTER_KEYS else CONTROL_KEYS

    data class State(val ctrlArmed: Boolean = false, val altArmed: Boolean = false)

    /**
     * Applies a tap. Returns the new state and the bytes to send (empty when the
     * tap only armed or disarmed a modifier).
     */
    fun onKeyTap(key: TerminalKey, state: State): Pair<State, String> = when (key.modifier) {
        KeyModifier.CTRL -> State(ctrlArmed = !state.ctrlArmed, altArmed = false) to ""
        KeyModifier.ALT -> State(ctrlArmed = false, altArmed = !state.altArmed) to ""
        KeyModifier.NONE -> {
            val payload = key.resolve(state.ctrlArmed, state.altArmed)
            // A modifier lasts for exactly one key press.
            State() to payload
        }
    }
}
