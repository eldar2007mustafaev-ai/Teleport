package com.teleport.so2.p2

import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.View
import kotlin.math.abs

class FloatValueHolder(var value: Float = 0f)

abstract class FloatPropertyCompat<T>(@Suppress("UNUSED_PARAMETER") name: String) {
    abstract fun getValue(obj: T): Float
    abstract fun setValue(obj: T, value: Float)
}

class SpringForce(var finalPosition: Float = 0f) {
    var stiffness: Float = 1500f
    var dampingRatio: Float = 0.5f

    companion object {
        const val DAMPING_RATIO_NO_BOUNCY: Float = 1.0f
    }
}

object DynamicAnimation {
    val SCALE_X: FloatPropertyCompat<View> = object : FloatPropertyCompat<View>("") {
        override fun getValue(obj: View): Float = obj.scaleX
        override fun setValue(obj: View, value: Float) { obj.scaleX = value }
    }
    val SCALE_Y: FloatPropertyCompat<View> = object : FloatPropertyCompat<View>("") {
        override fun getValue(obj: View): Float = obj.scaleY
        override fun setValue(obj: View, value: Float) { obj.scaleY = value }
    }
    val ROTATION: FloatPropertyCompat<View> = object : FloatPropertyCompat<View>("") {
        override fun getValue(obj: View): Float = obj.rotation
        override fun setValue(obj: View, value: Float) { obj.rotation = value }
    }
    val TRANSLATION_X: FloatPropertyCompat<View> = object : FloatPropertyCompat<View>("") {
        override fun getValue(obj: View): Float = obj.translationX
        override fun setValue(obj: View, value: Float) { obj.translationX = value }
    }
    val TRANSLATION_Y: FloatPropertyCompat<View> = object : FloatPropertyCompat<View>("") {
        override fun getValue(obj: View): Float = obj.translationY
        override fun setValue(obj: View, value: Float) { obj.translationY = value }
    }
}

class SpringAnimation private constructor(
    private val getter: () -> Float,
    private val setter: (Float) -> Unit,
    finalPos: Float,
    minVis: Float
) {
    var spring: SpringForce = SpringForce(finalPos)
    var minimumVisibleChange: Float = minVis
    var isRunning: Boolean = false
        private set

    private var value: Float = 0f
    private var velocity: Float = 0f
    private var lastFrameNs: Long = 0L
    private val updateListeners = ArrayList<(SpringAnimation, Float, Float) -> Unit>(2)
    private val endListeners = ArrayList<(SpringAnimation, Boolean, Float, Float) -> Unit>(2)

    private val frameCb = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return
            val dt = if (lastFrameNs == 0L) 0.008f else ((frameTimeNanos - lastFrameNs) * 1e-9f).coerceIn(0.001f, 0.033f)
            lastFrameNs = frameTimeNanos

            val target = spring.finalPosition
            val k = spring.stiffness.coerceAtLeast(1f)
            val d = spring.dampingRatio.coerceAtLeast(0.05f)
            val c = 2f * d * kotlin.math.sqrt(k.toDouble()).toFloat()

            val subDt = dt * 0.5f
            for (step in 0 until 2) {
                val disp = value - target
                val acc = -k * disp - c * velocity
                velocity += acc * subDt
                value += velocity * subDt
            }

            val posTol = (minimumVisibleChange * 0.75f).coerceAtLeast(0.0005f)
            val velTol = posTol * 62.5f
            if (abs(value - target) <= posTol && abs(velocity) <= velTol) {
                value = target
                velocity = 0f
                setter(value)
                val uSnap = ArrayList(updateListeners)
                for (i in 0 until uSnap.size) uSnap[i](this@SpringAnimation, value, 0f)
                finish(canceled = false)
            } else {
                setter(value)
                val uSnap = ArrayList(updateListeners)
                for (i in 0 until uSnap.size) uSnap[i](this@SpringAnimation, value, velocity)
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    constructor(holder: FloatValueHolder) : this(
        getter = { holder.value },
        setter = { holder.value = it },
        finalPos = holder.value,
        minVis = 1f
    )

    constructor(view: View, prop: FloatPropertyCompat<View>, finalPosition: Float) : this(
        getter = { prop.getValue(view) },
        setter = { prop.setValue(view, it) },
        finalPos = finalPosition,
        minVis = if (prop === DynamicAnimation.SCALE_X || prop === DynamicAnimation.SCALE_Y) 0.002f else 0.5f
    )

    constructor(obj: SpringOverscrollScrollView, prop: FloatPropertyCompat<SpringOverscrollScrollView>, finalPosition: Float) : this(
        getter = { prop.getValue(obj) },
        setter = { prop.setValue(obj, it) },
        finalPos = finalPosition,
        minVis = 0.5f
    )

    fun setStartVelocity(v: Float): SpringAnimation {
        velocity = v
        return this
    }

    fun addUpdateListener(l: (SpringAnimation, Float, Float) -> Unit): SpringAnimation {
        updateListeners.add(l)
        return this
    }

    fun addEndListener(l: (SpringAnimation, Boolean, Float, Float) -> Unit): SpringAnimation {
        endListeners.add(l)
        return this
    }

    fun start() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { start() }
            return
        }
        if (!isRunning) {
            value = getter()
            lastFrameNs = 0L
            isRunning = true
            Choreographer.getInstance().postFrameCallback(frameCb)
        }
    }

    fun animateToFinalPosition(finalPosition: Float) {
        spring.finalPosition = finalPosition
        if (!isRunning) start()
    }

    fun cancel() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { cancel() }
            return
        }
        if (isRunning) finish(canceled = true)
    }

    private fun finish(canceled: Boolean) {
        isRunning = false
        lastFrameNs = 0L
        runCatching { Choreographer.getInstance().removeFrameCallback(frameCb) }
        val snap = ArrayList(endListeners)
        for (i in 0 until snap.size) snap[i](this, canceled, value, velocity)
    }
}
