package com.example.engine

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.AvatarRigState
import com.example.model.PhotoAngle
import com.example.model.RigTelemetry

@SuppressLint("ClickableViewAccessibility")
@Composable
fun AvatarGLSurfaceView(
    rigState: AvatarRigState,
    photoBitmaps: Map<PhotoAngle, Bitmap>,
    zoomPulse: Pair<Long, Float>,
    onTelemetry: (RigTelemetry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val renderer = remember {
        AvatarGLRenderer(onTelemetry = onTelemetry)
    }

    val glView = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

            var lastX = 0f
            var lastY = 0f
            var isDragging = false

            val scaleDetector = ScaleGestureDetector(
                context,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        renderer.applyPinchZoom(detector.scaleFactor)
                        return true
                    }
                }
            )

            setOnTouchListener { _, event ->
                scaleDetector.onTouchEvent(event)
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        lastX = event.x
                        lastY = event.y
                        isDragging = true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (isDragging && event.pointerCount == 1 && !scaleDetector.isInProgress) {
                            val dx = event.x - lastX
                            val dy = event.y - lastY
                            lastX = event.x
                            lastY = event.y
                            // Dragging left/right orbits smoothly 360° around the avatar
                            renderer.applyOrbitDelta(dxDeg = -dx * 0.42f, dyDeg = dy * 0.28f)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isDragging = false
                    }
                }
                true
            }
        }
    }

    // Push rig state updates to GL thread
    LaunchedEffect(rigState) {
        renderer.updateState(rigState)
    }

    // Push Zoom In / Zoom Out button pulses
    LaunchedEffect(zoomPulse.first) {
        if (zoomPulse.first > 0L) {
            renderer.adjustZoomBy(zoomPulse.second)
        }
    }

    // Upload/remove Front, Left, Right textures safely
    LaunchedEffect(photoBitmaps) {
        for (angle in PhotoAngle.entries) {
            renderer.setPhotoBitmap(angle, photoBitmaps[angle])
        }
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier,
    )
}
