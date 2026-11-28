package com.example.redmilenswitcher

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executor

class MainActivity : Activity() {
    private lateinit var preview: TextureView
    private lateinit var status: TextView
    private lateinit var cameraManager: CameraManager
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var logicalId: String? = null
    private var physicalIds: List<String> = emptyList()
    private var selectedPhysicalId: String? = null
    private var previewSurface: Surface? = null
    private val cameraExecutor = Executor { command -> runOnUiThread(command) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
        buildUi()
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 100)
        } else {
            inspectCameras()
        }
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 28, 20, 20)
            setBackgroundColor(0xFF101114.toInt())
        }
        val heading = TextView(this).apply {
            text = "REDMI LENS SWITCHER"
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }
        preview = TextureView(this)
        status = TextView(this).apply {
            text = "Menyiapkan kamera…"
            textSize = 13f
            setTextColor(0xFFE0E0E0.toInt())
            setPadding(4, 12, 4, 12)
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val ultra = Button(this).apply { text = "0.6x"; setOnClickListener { selectPhysical("4") } }
        val main = Button(this).apply { text = "1x"; setOnClickListener { selectPhysical("0") } }
        buttons.addView(ultra, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(main, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(heading, LinearLayout.LayoutParams(-1, -2))
        page.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(status, LinearLayout.LayoutParams(-1, -2))
        page.addView(buttons, LinearLayout.LayoutParams(-1, -2))
        setContentView(page)

        preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                openLogicalCamera()
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                st.setDefaultBufferSize(width, height)
            }
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                closeCamera()
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    private fun inspectCameras() {
        try {
            val ids = cameraManager.cameraIdList
            val details = ids.mapNotNull { id ->
                runCatching {
                    val c = cameraManager.getCameraCharacteristics(id)
                    "$id (fisik: ${c.physicalCameraIds.joinToString().ifBlank { "—" }})"
                }.getOrNull()
            }
            // The requested logical ID is a device-specific hypothesis; verify it at runtime.
            logicalId = ids.firstOrNull { it == "6" }
            if (logicalId == null) {
                status.text = "Camera ID 6 tidak terlihat oleh aplikasi biasa. ID terdeteksi: ${details.joinToString(" | ")}"
                return
            }
            physicalIds = cameraManager.getCameraCharacteristics(logicalId!!).physicalCameraIds.toList()
            status.text = "Logical camera: $logicalId | Physical IDs: ${physicalIds.joinToString()}"
            if ("0" in physicalIds) selectedPhysicalId = "0"
            else selectedPhysicalId = physicalIds.firstOrNull()
            if (preview.isAvailable) openLogicalCamera()
        } catch (e: Exception) {
            status.text = "Gagal membaca kamera: ${e.message}"
        }
    }

    private fun openLogicalCamera() {
        val id = logicalId ?: run { inspectCameras(); return }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        startCameraThread()
        try {
            cameraManager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createPreviewSession()
                }
                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                    runOnUiThread { status.text = "Kamera terputus." }
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    runOnUiThread { status.text = "Camera2 error: $error" }
                }
            }, cameraHandler)
        } catch (e: Exception) {
            status.text = "Tidak bisa membuka kamera: ${e.message}"
        }
    }

    private fun createPreviewSession() {
        val device = cameraDevice ?: return
        val texture = preview.surfaceTexture ?: return
        val width = preview.width.coerceAtLeast(640)
        val height = preview.height.coerceAtLeast(480)
        texture.setDefaultBufferSize(width, height)
        previewSurface?.release()
        val surface = Surface(texture)
        previewSurface = surface
        try {
            val output = OutputConfiguration(surface)
            val physical = selectedPhysicalId
            if (physical != null && physical in physicalIds) output.setPhysicalCameraId(physical)
            val outputs = listOf(output)
            val config = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                outputs,
                cameraExecutor,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(newSession: CameraCaptureSession) {
                        session = newSession
                        try {
                            val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(surface)
                                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            }.build()
                            newSession.setRepeatingRequest(request, null, cameraHandler)
                            runOnUiThread {
                                status.text = "Preview aktif | Logical $logicalId | Physical ${physical ?: "default"}"
                            }
                        } catch (e: Exception) {
                            runOnUiThread { status.text = "Preview gagal: ${e.message}" }
                        }
                    }
                    override fun onConfigureFailed(failed: CameraCaptureSession) {
                        runOnUiThread { status.text = "Konfigurasi preview gagal untuk physical ID $physical" }
                    }
                }
            )
            device.createCaptureSession(config)
        } catch (e: Exception) {
            status.text = "Session gagal: ${e.message}"
        }
    }

    private fun selectPhysical(id: String) {
        if (id !in physicalIds) {
            Toast.makeText(this, "Physical camera ID $id tidak tersedia pada logical camera $logicalId", Toast.LENGTH_LONG).show()
            return
        }
        if (selectedPhysicalId == id && session != null) return
        selectedPhysicalId = id
        // Camera2 applies a physical ID to an output when the session is configured.
        // Reconfigure the preview session; some vendor HALs may not support every route.
        session?.close()
        session = null
        createPreviewSession()
    }

    private fun startCameraThread() {
        if (cameraThread != null) return
        cameraThread = HandlerThread("Camera2Thread").also { it.start() }
        cameraHandler = Handler(cameraThread!!.looper)
    }

    private fun closeCamera() {
        try { session?.close() } catch (_: Exception) {}
        session = null
        try { cameraDevice?.close() } catch (_: Exception) {}
        cameraDevice = null
        previewSurface?.release()
        previewSurface = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) inspectCameras()
        else status.text = "Izin kamera diperlukan untuk menjalankan aplikasi."
    }

    override fun onResume() {
        super.onResume()
        if (::preview.isInitialized && preview.isAvailable && cameraDevice == null &&
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            inspectCameras()
        }
    }

    override fun onPause() {
        closeCamera()
        super.onPause()
    }

    override fun onDestroy() {
        closeCamera()
        cameraThread?.quitSafely()
        cameraThread = null
        cameraHandler = null
        super.onDestroy()
    }
}
