package com.example.frameforge.motion

import com.example.frameforge.model.MotionEasingPreset
import kotlin.math.abs

/**
 * 1D CSS/NLE Cubic Bezier solver from `P0=(0,0)` to `P3=(1,1)` with handle control points
 * `P1=(x1,y1)` (`x1 in 0..1`) and `P2=(x2,y2)` (`x2 in 0..1`).
 *
 * Uses Newton-Raphson iteration guarded by binary bisection so `x -> t -> y` is always
 * strictly convergent across steep curves and overshoot (`y1/y2` outside `0..1`).
 */
object CubicBezierSolver {

    private const val EPSILON = 1e-5f
    private const val MIN_SLOPE = 1e-4f
    private const val MAX_Y = 1.5f
    private const val MIN_Y = -0.5f

    fun sampleCoord(t: Float, p1: Float, p2: Float): Float {
        val u = 1f - t
        return (3f * u * u * t * p1) + (3f * u * t * t * p2) + (t * t * t)
    }

    fun sampleDerivative(t: Float, p1: Float, p2: Float): Float {
        val u = 1f - t
        return (3f * u * u * p1) + (6f * u * t * (p2 - p1)) + (3f * t * t * (1f - p2))
    }

    fun solveTForX(x: Float, cx1: Float, cx2: Float): Float {
        val x1 = cx1.coerceIn(0f, 1f)
        val x2 = cx2.coerceIn(0f, 1f)
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        if (abs(x1 - 0f) < EPSILON && abs(x2 - 1f) < EPSILON && cx1 == cx2) {
            return x
        }

        // Initial guess by Newton-Raphson
        var t = x
        for (i in 0 until 6) {
            val err = sampleCoord(t, x1, x2) - x
            if (abs(err) < EPSILON) return t.coerceIn(0f, 1f)
            val dx = sampleDerivative(t, x1, x2)
            if (abs(dx) < MIN_SLOPE) break
            t = (t - err / dx).coerceIn(0f, 1f)
        }

        // Guaranteed convergent bisection fallback
        var lo = 0f
        var hi = 1f
        t = x
        for (i in 0 until 20) {
            val curX = sampleCoord(t, x1, x2)
            val diff = curX - x
            if (abs(diff) < EPSILON) return t
            if (diff < 0f) lo = t else hi = t
            t = 0.5f * (lo + hi)
        }
        return t
    }

    /**
     * Evaluates progress `y` at normalized time fraction `x in 0..1`.
     * Endpoints are exact (`0f` at `<= 0f`, `1f` at `>= 1f`).
     */
    fun evaluateValue(
        fractionX: Float,
        cx1: Float,
        cy1: Float,
        cx2: Float,
        cy2: Float
    ): Float {
        if (fractionX <= 0f) return 0f
        if (fractionX >= 1f) return 1f
        val x1 = cx1.coerceIn(0f, 1f)
        val x2 = cx2.coerceIn(0f, 1f)
        val y1 = cy1.coerceIn(MIN_Y, MAX_Y)
        val y2 = cy2.coerceIn(MIN_Y, MAX_Y)
        if (abs(x1 - y1) < EPSILON && abs(x2 - y2) < EPSILON) {
            return fractionX
        }
        val t = solveTForX(fractionX, x1, x2)
        return sampleCoord(t, y1, y2)
    }

    fun evaluatePreset(fractionX: Float, preset: MotionEasingPreset): Float =
        evaluateValue(fractionX, preset.cx1, preset.cy1, preset.cx2, preset.cy2)

    /**
     * Normalized velocity `dy/dx = (dy/dt) / (dx/dt)` at normalized time `fractionX in 0..1`.
     */
    fun evaluateVelocity(
        fractionX: Float,
        cx1: Float,
        cy1: Float,
        cx2: Float,
        cy2: Float
    ): Float {
        val x = fractionX.coerceIn(0f, 1f)
        val x1 = cx1.coerceIn(0f, 1f)
        val x2 = cx2.coerceIn(0f, 1f)
        val y1 = cy1.coerceIn(MIN_Y, MAX_Y)
        val y2 = cy2.coerceIn(MIN_Y, MAX_Y)
        val t = solveTForX(x, x1, x2)
        val dx = sampleDerivative(t, x1, x2)
        val dy = sampleDerivative(t, y1, y2)
        return if (abs(dx) < 0.02f) {
            (dy / 0.02f).coerceIn(-6f, 6f)
        } else {
            (dy / dx).coerceIn(-6f, 6f)
        }
    }

    fun sampleValueCurve(
        cx1: Float,
        cy1: Float,
        cx2: Float,
        cy2: Float,
        steps: Int = 48
    ): List<Float> {
        val count = steps.coerceAtLeast(2)
        return (0..count).map { idx ->
            evaluateValue(idx.toFloat() / count.toFloat(), cx1, cy1, cx2, cy2)
        }
    }

    fun sampleVelocityCurve(
        cx1: Float,
        cy1: Float,
        cx2: Float,
        cy2: Float,
        steps: Int = 48
    ): List<Float> {
        val count = steps.coerceAtLeast(2)
        return (0..count).map { idx ->
            evaluateVelocity(idx.toFloat() / count.toFloat(), cx1, cy1, cx2, cy2)
        }
    }
}
