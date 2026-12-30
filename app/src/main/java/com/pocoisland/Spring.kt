package com.pocoisland

import kotlin.math.abs
import kotlin.math.min

/** Damped spring, stepped once per screen frame. */
class Spring(var value: Float) {
    var target = value
    var velocity = 0f
    fun step(dt: Float, stiffness: Float, damping: Float) {
        var left = min(dt, 0.05f)
        val friction = 2f * damping * kotlin.math.sqrt(stiffness)
        while (left > 0f) {
            val h = min(left, 0.004f)
            velocity += (stiffness * (target - value) - friction * velocity) * h
            value += velocity * h
            left -= h
        }
        if (settled) { value = target; velocity = 0f }
    }
    val settled get() = abs(target - value) < 0.4f && abs(velocity) < 8f
}
