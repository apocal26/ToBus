@file:Suppress("DEPRECATION")

package com.tobus.ui.linepicker

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import kotlin.math.abs

/**
 * The back camera shown in [view], reading QR codes until [stop]. The old camera interface on purpose: it is in every Android this
 * app runs on and needs no other library. Opening and reading happen on a thread of their own, answers come on the main one.
 * Pictures stay in memory only for as long as it takes to read them.
 */
internal class StopQrCamera(
    private val view: TextureView,
    private val rotation: Int,
    private val onText: (String) -> Unit,
    private val onFailure: () -> Unit,
) : TextureView.SurfaceTextureListener {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("stop-qr").apply { start() }
    private val worker = Handler(thread.looper)
    private var camera: Camera? = null

    @Volatile
    private var isStopped = false

    fun start() {
        view.surfaceTextureListener = this
        view.surfaceTexture?.let(::open)
    }

    fun stop() {
        isStopped = true
        view.surfaceTextureListener = null
        worker.post {
            runCatching {
                camera?.setPreviewCallback(null)
                camera?.stopPreview()
            }
            runCatching { camera?.release() }
            camera = null
            thread.quitSafely()
        }
    }

    private fun open(surface: SurfaceTexture) {
        worker.post {
            if (isStopped || camera != null) return@post
            // In use by another app, or refused by the phone: no reason to close this one
            runCatching { begin(surface) }.onFailure {
                runCatching { camera?.release() }
                camera = null
                main.post { if (!isStopped) onFailure() }
            }
        }
    }

    private fun begin(surface: SurfaceTexture) {
        val info = Camera.CameraInfo()
        val id = (0 until Camera.getNumberOfCameras()).firstOrNull {
            Camera.getCameraInfo(it, info)
            info.facing == Camera.CameraInfo.CAMERA_FACING_BACK
        } ?: error("no back camera")
        val opened = Camera.open(id)
        camera = opened
        val settings = opened.parameters
        // Enough to read a code at arm's length, and light to go through on an old phone
        val size = settings.supportedPreviewSizes.minByOrNull { abs(it.width * it.height - 1280 * 720) } ?: error("no size")
        settings.setPreviewSize(size.width, size.height)
        listOf(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE, Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)
            .firstOrNull { it in settings.supportedFocusModes.orEmpty() }
            ?.let { settings.focusMode = it }
        opened.parameters = settings
        val turned = (info.orientation - degrees(rotation) + 360) % 360
        opened.setDisplayOrientation(turned)
        opened.setPreviewTexture(surface)
        val isUpright = turned % 180 != 0
        main.post { fill(if (isUpright) size.height else size.width, if (isUpright) size.width else size.height) }
        opened.startPreview()
        readNext(opened, size.width, size.height)
    }

    /** One picture at a time: the next is asked for only when this has been read, so a slow phone never falls behind. */
    private fun readNext(from: Camera, width: Int, height: Int) {
        if (isStopped) return
        from.setOneShotPreviewCallback { picture, _ ->
            val text = picture?.let { qrTextIn(it, width, height) }
            if (text != null) main.post { if (!isStopped) onText(text) }
            if (!isStopped) worker.postDelayed({ runCatching { readNext(from, width, height) } }, PAUSE_MS)
        }
    }

    /** The view stretches the picture to its own shape: scaled back, it fills the square and the sides are cut. */
    private fun fill(pictureWidth: Int, pictureHeight: Int) {
        if (view.width == 0 || view.height == 0) return
        val scale = maxOf(view.width / pictureWidth.toFloat(), view.height / pictureHeight.toFloat())
        view.setTransform(
            Matrix().apply {
                setScale(
                    pictureWidth * scale / view.width,
                    pictureHeight * scale / view.height,
                    view.width / 2f,
                    view.height / 2f,
                )
            },
        )
    }

    private fun degrees(rotation: Int) = when (rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = open(surface)
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private companion object {
        const val PAUSE_MS = 120L
    }
}
