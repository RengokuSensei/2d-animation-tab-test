package com.example.frameforge.engine

import android.view.MotionEvent
import com.example.frameforge.model.PalmRejectionMode
import com.example.frameforge.ui.a2.FingerTouchMode

/**
 * Pure Kotlin pointer classifier for stylus drawing vs resting palm rejection.
 * Checks all active pointer indices so a resting palm on index 0 never steals
 * priority from a stylus arriving on index 1 or trigger accidental pinch-zoom.
 */
object StylusPalmFilter {

    const val PALM_TOUCH_MAJOR_PX = 140f
    const val STYLUS_HOVER_GRACE_MS = 600L

    data class PointerDecision(
        val activePointerIndex: Int,
        val isStylus: Boolean,
        val hasAnyPalmContact: Boolean,
        val isStylusNearby: Boolean,
        val shouldRejectDraw: Boolean,
        val allowTwoFingerPinch: Boolean
    )

    fun isStylusToolType(toolType: Int): Boolean {
        return toolType == MotionEvent.TOOL_TYPE_STYLUS ||
            toolType == MotionEvent.TOOL_TYPE_ERASER
    }

    fun evaluate(
        toolTypes: IntArray,
        touchMajors: FloatArray,
        palmRejectionMode: PalmRejectionMode,
        fingerTouchMode: FingerTouchMode,
        isStylusStrokeInProgress: Boolean,
        isStylusHovering: Boolean,
        millisSinceLastStylusHover: Long
    ): PointerDecision {
        val count = toolTypes.size
        var stylusIdx = -1
        var anyPalm = false

        for (i in 0 until count) {
            if (stylusIdx < 0 && isStylusToolType(toolTypes[i])) {
                stylusIdx = i
            } else if (i < touchMajors.size && touchMajors[i] > PALM_TOUCH_MAJOR_PX) {
                anyPalm = true
            }
        }

        val activeIndex = if (stylusIdx >= 0) stylusIdx else 0
        val isStylus = stylusIdx >= 0
        val withinGrace = millisSinceLastStylusHover in 0L..STYLUS_HOVER_GRACE_MS
        val isStylusNearby = isStylus || isStylusStrokeInProgress || isStylusHovering || withinGrace
        val isFingerBlocked = !isStylus && fingerTouchMode == FingerTouchMode.IGNORE

        val rejectDraw = when (palmRejectionMode) {
            PalmRejectionMode.STYLUS_ONLY -> !isStylus
            PalmRejectionMode.AUTOMATIC -> !isStylus && (anyPalm || isStylusNearby || isFingerBlocked || count > 1)
            PalmRejectionMode.FINGER_AND_STYLUS -> !isStylus && (anyPalm || isFingerBlocked || count > 1)
        }

        val allowPinch = count >= 2 && !isStylusNearby && !anyPalm

        return PointerDecision(
            activePointerIndex = activeIndex,
            isStylus = isStylus,
            hasAnyPalmContact = anyPalm,
            isStylusNearby = isStylusNearby,
            shouldRejectDraw = rejectDraw,
            allowTwoFingerPinch = allowPinch
        )
    }

    fun evaluateMotionEvent(
        motionEvent: MotionEvent,
        palmRejectionMode: PalmRejectionMode,
        fingerTouchMode: FingerTouchMode,
        isStylusStrokeInProgress: Boolean,
        isStylusHovering: Boolean,
        millisSinceLastStylusHover: Long
    ): PointerDecision {
        val count = motionEvent.pointerCount.coerceAtLeast(1)
        val tools = IntArray(count)
        val majors = FloatArray(count)
        for (i in 0 until count) {
            tools[i] = motionEvent.getToolType(i)
            majors[i] = motionEvent.getTouchMajor(i)
        }
        return evaluate(
            toolTypes = tools,
            touchMajors = majors,
            palmRejectionMode = palmRejectionMode,
            fingerTouchMode = fingerTouchMode,
            isStylusStrokeInProgress = isStylusStrokeInProgress,
            isStylusHovering = isStylusHovering,
            millisSinceLastStylusHover = millisSinceLastStylusHover
        )
    }
}
