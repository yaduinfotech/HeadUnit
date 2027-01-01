package com.example.input

import android.view.KeyEvent

/**
 * Semantic classification for hardware steering wheel & head unit buttons forwarded to Android Auto.
 */
enum class SteeringWheelAction(val label: String) {
    PLAY("Play"),
    PAUSE("Pause"),
    PLAY_PAUSE("Play / Pause"),
    NEXT_TRACK("Next Track"),
    PREVIOUS_TRACK("Previous Track"),
    STOP("Stop"),
    VOICE_ASSISTANT("Voice Assistant"),
    NAVIGATION("Navigation"),
    CALL("Call"),
}

/**
 * Normalized hardware button mapping ready for protobuf serialization onto Channel 6 (INPUT)
 * and, where applicable, an immediate Voice Session request on the Control channel.
 */
data class MappedSteeringKey(
    val wireKeyCode: Int,
    val action: SteeringWheelAction,
    val isDown: Boolean,
    val isLongPress: Boolean,
    val triggerVoiceSession: Boolean = false,
)

/**
 * Maps raw Android [KeyEvent] codes from aftermarket steering wheel control (SWC) adapters,
 * Bluetooth media remotes, and head-unit bezels into Android Auto-compatible key events.
 *
 * Volume keys (`VOLUME_UP`, `VOLUME_DOWN`, `VOLUME_MUTE`) are intentionally left unhandled so
 * the head unit OS continues controlling amplifier volume directly.
 */
object SteeringWheelKeyMapper {

    fun map(
        keyCode: Int,
        action: Int,
        repeatCount: Int = 0,
        isLongPress: Boolean = false,
    ): MappedSteeringKey? {
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return null
        val isDown = action == KeyEvent.ACTION_DOWN

        val (wireKeyCode, mappedAction, isVoiceTrigger, suppressRepeat) = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY ->
                Quad(KeyEvent.KEYCODE_MEDIA_PLAY, SteeringWheelAction.PLAY, false, true)

            KeyEvent.KEYCODE_MEDIA_PAUSE ->
                Quad(KeyEvent.KEYCODE_MEDIA_PAUSE, SteeringWheelAction.PAUSE, false, true)

            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK,
            -> Quad(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, SteeringWheelAction.PLAY_PAUSE, false, true)

            KeyEvent.KEYCODE_MEDIA_NEXT ->
                Quad(KeyEvent.KEYCODE_MEDIA_NEXT, SteeringWheelAction.NEXT_TRACK, false, true)

            KeyEvent.KEYCODE_MEDIA_PREVIOUS ->
                Quad(KeyEvent.KEYCODE_MEDIA_PREVIOUS, SteeringWheelAction.PREVIOUS_TRACK, false, true)

            KeyEvent.KEYCODE_MEDIA_STOP ->
                Quad(KeyEvent.KEYCODE_MEDIA_STOP, SteeringWheelAction.STOP, false, true)

            KeyEvent.KEYCODE_VOICE_ASSIST,
            KeyEvent.KEYCODE_ASSIST,
            -> Quad(KeyEvent.KEYCODE_VOICE_ASSIST, SteeringWheelAction.VOICE_ASSISTANT, true, true)

            KeyEvent.KEYCODE_SEARCH ->
                Quad(KeyEvent.KEYCODE_SEARCH, SteeringWheelAction.VOICE_ASSISTANT, true, true)

            KeyEvent.KEYCODE_CALL,
            KeyEvent.KEYCODE_ENDCALL,
            -> Quad(keyCode, SteeringWheelAction.CALL, false, true)

            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            -> Quad(keyCode, SteeringWheelAction.NAVIGATION, false, false)

            else -> return null
        }

        // Prevent held media/voice buttons from double-toggling playback or spamming track skips
        if (suppressRepeat && isDown && repeatCount > 0) {
            return null
        }

        return MappedSteeringKey(
            wireKeyCode = wireKeyCode,
            action = mappedAction,
            isDown = isDown,
            isLongPress = isLongPress,
            triggerVoiceSession = isVoiceTrigger && isDown,
        )
    }

    private data class Quad(
        val wireKeyCode: Int,
        val action: SteeringWheelAction,
        val isVoiceTrigger: Boolean,
        val suppressRepeat: Boolean,
    )
}
