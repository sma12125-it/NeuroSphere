package com.example.interaction

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import com.example.particle.TouchMode
import com.example.render.ParticleRenderer
import kotlin.math.abs

/**
 * Coordinates multi-touch gestures directly over the OpenGL rendering surface:
 * - Single tap: localized 3D particle shockwave & ripple
 * - Double tap: restore default Brain shape & reset camera
 * - Touch & hold / 1-finger drag: move 3D interaction point (or orbit when ORBIT mode is selected)
 * - Two-finger drag: rotate 3D object
 * - Pinch: zoom in/out
 */
class TouchInteractionController(
    context: Context,
    private val renderer: ParticleRenderer,
    private val onDoubleTapReset: () -> Unit
) {
    var activeTouchMode: TouchMode = TouchMode.REPEL
    var sensitivity: Float = 1.0f

    private var isMultiTouch = false
    private var isScaling = false
    private var prevMidX = 0f
    private var prevMidY = 0f
    private var prevSingleX = 0f
    private var prevSingleY = 0f
    private var hasSingleDown = false

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                renderer.triggerTapImpulse(e.x, e.y, strength = 1.15f)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                renderer.resetCamera()
                renderer.triggerTapImpulse(e.x, e.y, strength = 1.35f)
                onDoubleTapReset()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (!isMultiTouch && activeTouchMode != TouchMode.ORBIT) {
                    renderer.setTouchState(true, e.x, e.y, activeTouchMode)
                }
            }
        }
    )

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isScaling = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                renderer.adjustZoom(detector.scaleFactor)
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isScaling = false
            }
        }
    )

    fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        val pointerCount = event.pointerCount
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isMultiTouch = false
                hasSingleDown = true
                prevSingleX = event.x
                prevSingleY = event.y
                if (activeTouchMode != TouchMode.ORBIT) {
                    renderer.setTouchState(true, event.x, event.y, activeTouchMode)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                isMultiTouch = true
                hasSingleDown = false
                renderer.setTouchState(false, 0f, 0f, activeTouchMode)
                if (pointerCount >= 2) {
                    prevMidX = (event.getX(0) + event.getX(1)) * 0.5f
                    prevMidY = (event.getY(0) + event.getY(1)) * 0.5f
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (pointerCount >= 2) {
                    isMultiTouch = true
                    val midX = (event.getX(0) + event.getX(1)) * 0.5f
                    val midY = (event.getY(0) + event.getY(1)) * 0.5f
                    val dx = midX - prevMidX
                    val dy = midY - prevMidY
                    if (abs(dx) < 120f && abs(dy) < 120f) {
                        val rotFactor = 0.0052f * sensitivity
                        renderer.addOrbitRotation(dx * rotFactor, dy * rotFactor)
                    }
                    prevMidX = midX
                    prevMidY = midY
                } else if (!isMultiTouch && hasSingleDown) {
                    if (activeTouchMode == TouchMode.ORBIT) {
                        val dx = event.x - prevSingleX
                        val dy = event.y - prevSingleY
                        val rotFactor = 0.0048f * sensitivity
                        renderer.addOrbitRotation(dx * rotFactor, dy * rotFactor)
                    } else {
                        renderer.setTouchState(true, event.x, event.y, activeTouchMode)
                    }
                    prevSingleX = event.x
                    prevSingleY = event.y
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (pointerCount <= 2) {
                    prevMidX = event.getX(0)
                    prevMidY = event.getY(0)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                hasSingleDown = false
                isMultiTouch = false
                renderer.setTouchState(false, event.x, event.y, activeTouchMode)
            }
        }
        return true
    }
}

class NeuroGLSurfaceView(
    context: Context,
    renderer: ParticleRenderer,
    private val touchController: TouchInteractionController
) : GLSurfaceView(context) {

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return touchController.onTouchEvent(event)
    }
}
