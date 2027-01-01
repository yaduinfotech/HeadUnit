package com.example.input

import android.view.MotionEvent
import kotlin.math.roundToInt

/**
 * Android Auto Input Channel (Channel 6) message identifiers.
 */
object AapInputMessageId {
    const val INPUT_EVENT_INDICATION = 0x8001
    const val BINDING_REQUEST = 0x8002
    const val BINDING_RESPONSE = 0x8003
}

/**
 * Protobuf `TouchAction` enum values expected by Android Auto projection.
 */
enum class TouchAction(val wireValue: Int, val label: String) {
    PRESS(0, "PRESS"),
    RELEASE(1, "RELEASE"),
    DRAG(2, "DRAG"),
    POINTER_DOWN(5, "PTR_DOWN"),
    POINTER_UP(6, "PTR_UP"),
    ;

    companion object {
        fun fromMotionEventAction(actionMasked: Int): TouchAction? = when (actionMasked) {
            MotionEvent.ACTION_DOWN -> PRESS
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> RELEASE
            MotionEvent.ACTION_MOVE -> DRAG
            MotionEvent.ACTION_POINTER_DOWN -> POINTER_DOWN
            MotionEvent.ACTION_POINTER_UP -> POINTER_UP
            else -> null
        }
    }
}

data class NormalizedTouchPointer(
    val pointerId: Int,
    val x: Int,
    val y: Int,
)

data class ProjectedTouchEvent(
    val timestampUs: Long,
    val action: TouchAction,
    val actionIndex: Int,
    val pointers: List<NormalizedTouchPointer>,
)

data class TouchTelemetry(
    val eventsCaptured: Long = 0L,
    val eventsSentToTransport: Long = 0L,
    val lastAction: String = "—",
    val lastX: Int = 0,
    val lastY: Int = 0,
    val lastPointerCount: Int = 0,
    val lastPayloadBytes: Int = 0,
    val activePointers: List<NormalizedTouchPointer> = emptyList(),
)

/**
 * Normalizes [MotionEvent] touch coordinates from the head-unit [android.view.SurfaceView]
 * dimensions into the target Android Auto projected screen resolution and serializes them
 * into protobuf `InputEventIndication (0x8001)` wire bytes.
 */
object TouchEventSerializer {

    /**
     * Maps view pixel `(rawX, rawY)` into projected `[0..targetWidth] x [0..targetHeight]`,
     * accounting for aspect-ratio letterboxing inside the container.
     */
    fun normalizeCoordinate(
        rawX: Float,
        rawY: Float,
        viewWidth: Int,
        viewHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): Pair<Int, Int> {
        if (viewWidth <= 0 || viewHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) {
            return 0 to 0
        }
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
        val targetAspect = targetWidth.toFloat() / targetHeight.toFloat()

        val contentWidth: Float
        val contentHeight: Float
        val offsetX: Float
        val offsetY: Float

        if (viewAspect > targetAspect) {
            contentHeight = viewHeight.toFloat()
            contentWidth = contentHeight * targetAspect
            offsetX = (viewWidth - contentWidth) / 2f
            offsetY = 0f
        } else {
            contentWidth = viewWidth.toFloat()
            contentHeight = contentWidth / targetAspect
            offsetX = 0f
            offsetY = (viewHeight - contentHeight) / 2f
        }

        val normX = (((rawX - offsetX) / contentWidth) * targetWidth)
            .roundToInt()
            .coerceIn(0, targetWidth)
        val normY = (((rawY - offsetY) / contentHeight) * targetHeight)
            .roundToInt()
            .coerceIn(0, targetHeight)
        return normX to normY
    }

    fun fromMotionEvent(
        event: MotionEvent,
        viewWidth: Int,
        viewHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): ProjectedTouchEvent? {
        val action = TouchAction.fromMotionEventAction(event.actionMasked) ?: return null
        val pointers = ArrayList<NormalizedTouchPointer>(event.pointerCount)
        for (i in 0 until event.pointerCount) {
            val (nx, ny) = normalizeCoordinate(
                rawX = event.getX(i),
                rawY = event.getY(i),
                viewWidth = viewWidth,
                viewHeight = viewHeight,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
            )
            pointers.add(
                NormalizedTouchPointer(
                    pointerId = event.getPointerId(i),
                    x = nx,
                    y = ny,
                ),
            )
        }
        val actionIndex = event.actionIndex.coerceIn(0, (pointers.size - 1).coerceAtLeast(0))
        return ProjectedTouchEvent(
            timestampUs = event.eventTime * 1_000L,
            action = action,
            actionIndex = actionIndex,
            pointers = pointers,
        )
    }

    /**
     * Serializes a [ProjectedTouchEvent] into Android Auto protobuf `InputEventIndication`:
     * ```
     * message InputEventIndication {
     *   uint64 timestamp = 1;
     *   TouchEvent touch_event = 2;
     * }
     * message TouchEvent {
     *   repeated Pointer pointer = 1; // x=1, y=2, pointer_id=3
     *   uint32 action_index = 2;
     *   TouchAction action = 3;
     * }
     * ```
     */
    fun serializeInputEventIndication(touchEvent: ProjectedTouchEvent): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, touchEvent.timestampUs)
            writeSubmessage(2) {
                for (pointer in touchEvent.pointers) {
                    writeSubmessage(1) {
                        writeVarintField(1, pointer.x)
                        writeVarintField(2, pointer.y)
                        writeVarintField(3, pointer.pointerId)
                    }
                }
                writeVarintField(2, touchEvent.actionIndex)
                writeVarintField(3, touchEvent.action.wireValue)
            }
        }.toByteArray()
    }

    /**
     * Serializes a hardware/steering-wheel key press into Android Auto protobuf
     * `InputEventIndication { uint64 timestamp = 1; KeyEvent key_event = 3 { repeated Key keys = 1; } }`.
     */
    fun serializeKeyEventIndication(
        timestampUs: Long,
        keyCode: Int,
        isDown: Boolean,
        isLongPress: Boolean = false,
    ): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, timestampUs)
            writeSubmessage(3) {
                writeSubmessage(1) {
                    writeVarintField(1, keyCode)
                    writeBooleanField(2, isDown)
                    writeVarintField(3, 0) // metastate
                    writeBooleanField(4, isLongPress)
                }
            }
        }.toByteArray()
    }
}
