package com.suhub.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.Settings
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.suhub.app.Tokens

/** Camera QR scanner with a clean runtime permission ask and denial handling. */
@Composable
fun QrScanPanel(onScanned: (String) -> Unit) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        denied = !granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }
    if (hasPermission) {
        Box(Modifier.fillMaxSize()) {
            QrCameraPreview(
                modifier = Modifier.fillMaxSize(),
                onDecoded = { value -> onScanned(value) }
            )
            Text(
                text = "Point the camera at a QR code",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.BottomCenter).padding(Tokens.Space20.dp)
            )
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(Tokens.Space20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (denied) "Camera permission is off" else "Camera permission is needed to scan",
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(
                text = "Allow camera access to scan QR codes. Camera stays off until a scan is open.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                Button(
                    onClick = { launcher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Allow") }
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + context.packageName)
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Throwable) {
                        }
                    },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Settings") }
            }
        }
    }
}

@Composable
private fun QrCameraPreview(modifier: Modifier = Modifier, onDecoded: (String) -> Unit) {
    val current by rememberUpdatedState(onDecoded)
    var handled by remember { mutableStateOf(false) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            QrCameraView(ctx) { value ->
                if (!handled) {
                    handled = true
                    current(value)
                }
            }
        }
    )
}

@SuppressLint("MissingPermission")
private class QrCameraView(context: Context, private val onDecoded: (String) -> Unit) : FrameLayout(context) {
    private val texture = TextureView(context)
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSize = Size(640, 480)
    private var decoding = false
    private var released = false
    private val main = Handler(Looper.getMainLooper())
    private val zxing = QRCodeReader()
    private val hints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)
    )

    init {
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                start()
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                stop()
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    private fun start() {
        if (released || handler != null) return
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val id = try {
            manager.cameraIdList.firstOrNull { cid ->
                manager.getCameraCharacteristics(cid).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
        } catch (_: Throwable) {
            null
        } ?: return
        val map = try {
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        } catch (_: Throwable) {
            null
        }
        val sizes = try {
            map?.getOutputSizes(ImageFormat.YUV_420_888)
        } catch (_: Throwable) {
            null
        }
        if (sizes != null && sizes.isNotEmpty()) {
            previewSize = sizes.filter { it.width <= 1280 && it.height <= 720 }
                .maxByOrNull { it.width * it.height }
                ?: sizes.minByOrNull { it.width * it.height } ?: previewSize
        }
        val t = HandlerThread("suhub-qr").also { it.start() }
        thread = t
        val h = Handler(t.looper)
        handler = h
        val st = texture.surfaceTexture ?: return
        st.setDefaultBufferSize(previewSize.width, previewSize.height)
        val previewSurface = Surface(st)
        val imgReader = ImageReader.newInstance(
            previewSize.width,
            previewSize.height,
            ImageFormat.YUV_420_888,
            2
        )
        reader = imgReader
        imgReader.setOnImageAvailableListener({ r -> decodeLatest(r) }, h)
        try {
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    if (released) {
                        cam.close()
                        return
                    }
                    camera = cam
                    val surfaces = listOf(previewSurface, imgReader.surface)
                    try {
                        cam.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                if (released) return
                                session = s
                                try {
                                    val request = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                                    request.addTarget(previewSurface)
                                    request.addTarget(imgReader.surface)
                                    try {
                                        request.set(
                                            CaptureRequest.CONTROL_AF_MODE,
                                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                                        )
                                    } catch (_: Throwable) {
                                    }
                                    s.setRepeatingRequest(request.build(), null, h)
                                } catch (_: Throwable) {
                                }
                            }

                            override fun onConfigureFailed(s: CameraCaptureSession) {}
                        }, h)
                    } catch (_: Throwable) {
                    }
                }

                override fun onDisconnected(cam: CameraDevice) {
                    cam.close()
                    camera = null
                }

                override fun onError(cam: CameraDevice, error: Int) {
                    cam.close()
                    camera = null
                }
            }, h)
        } catch (_: Throwable) {
        }
    }

    private fun decodeLatest(r: ImageReader) {
        val image = try {
            r.acquireLatestImage()
        } catch (_: Throwable) {
            null
        } ?: return
        try {
            if (decoding) return
            decoding = true
            val plane = image.planes[0]
            val w = image.width
            val h = image.height
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val buf = plane.buffer
            val data = ByteArray(w * h)
            buf.rewind()
            if (pixelStride == 1 && rowStride == w) {
                buf.get(data, 0, minOf(buf.remaining(), data.size))
            } else {
                for (row in 0 until h) {
                    val rowStart = row * rowStride
                    for (col in 0 until w) {
                        val idx = rowStart + col * pixelStride
                        data[row * w + col] = if (idx < buf.limit()) buf.get(idx) else 0
                    }
                }
            }
            val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val value = try {
                zxing.decode(bitmap, hints)?.text
            } catch (_: NotFoundException) {
                null
            } catch (_: Throwable) {
                null
            }
            if (!value.isNullOrBlank()) {
                main.post { onDecoded(value) }
            }
        } finally {
            try {
                image.close()
            } catch (_: Throwable) {
            }
            decoding = false
        }
    }

    private fun stop() {
        try {
            session?.close()
        } catch (_: Throwable) {
        }
        session = null
        try {
            camera?.close()
        } catch (_: Throwable) {
        }
        camera = null
        try {
            reader?.close()
        } catch (_: Throwable) {
        }
        reader = null
        try {
            thread?.quitSafely()
        } catch (_: Throwable) {
        }
        thread = null
        handler = null
    }

    override fun onDetachedFromWindow() {
        released = true
        stop()
        super.onDetachedFromWindow()
    }
}
