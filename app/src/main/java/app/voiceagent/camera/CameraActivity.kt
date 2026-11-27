package app.voiceagent.camera

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.voiceagent.brain.Brain
import app.voiceagent.core.Lang
import app.voiceagent.core.Replies
import app.voiceagent.output.Feedback
import app.voiceagent.ui.VyomColors
import app.voiceagent.ui.VyomTheme
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * "Ye padho" / "mere saamne kya hai": opens the camera, takes a picture by itself after a
 * moment (no need to find a button), then reads the text aloud (English and Hindi, offline)
 * or describes the scene with the offline brain. Tap anywhere to try again.
 */
class CameraActivity : ComponentActivity() {
    private lateinit var feedback: Feedback
    private lateinit var lang: Lang
    private var mode = MODE_READ
    private var capture: ImageCapture? = null
    private var job: Job? = null

    private var status by mutableStateOf("")
    private var busy by mutableStateOf(false)

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            status = guidance()
            feedback.say(status, autoSilent = false)
        } else {
            feedback.say(Replies.needCamera(lang), autoSilent = false)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        feedback = Feedback.get(applicationContext)
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_READ
        lang = runCatching { Lang.valueOf(intent.getStringExtra(EXTRA_LANG) ?: "EN") }.getOrDefault(Lang.EN)
        status = guidance()

        val hasCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasCamera) feedback.say(status, autoSilent = false) else askCamera.launch(Manifest.permission.CAMERA)

        setContent {
            VyomTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable(enabled = !busy) { shoot() },
                ) {
                    AndroidView(
                        factory = { ctx -> PreviewView(ctx).also { bindCamera(it) } },
                        modifier = Modifier.fillMaxSize(),
                    )
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(VyomColors.Night.copy(alpha = 0.86f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .navigationBarsPadding()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            status,
                            style = MaterialTheme.typography.titleLarge,
                            color = VyomColors.Text,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { shoot() },
                                enabled = !busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 64.dp),
                            ) { Text(if (mode == MODE_READ) "Read" else "Describe", style = MaterialTheme.typography.titleMedium) }
                            OutlinedButton(
                                onClick = { finish() },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 64.dp),
                            ) { Text("Close", style = MaterialTheme.typography.titleMedium) }
                        }
                    }
                }
            }
        }
    }

    private fun guidance() = if (mode == MODE_READ) Replies.openingCamera(lang) else Replies.lookingAround(lang)

    private fun bindCamera(view: PreviewView) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isFinishing || isDestroyed) return@addListener
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val shot = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, shot)
                capture = shot
                // Take the first picture by itself, so a blind user never has to find a button.
                lifecycleScope.launch {
                    delay(AUTO_SHOT_MS)
                    feedback.awaitSilence()
                    shoot()
                }
            } catch (e: Exception) {
                status = Replies.somethingWentWrong(lang)
                feedback.say(status, autoSilent = false)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun shoot() {
        val shot = capture ?: return
        if (busy) return
        busy = true
        feedback.buzz()
        shot.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = try {
                        image.toUprightBitmap()
                    } finally {
                        image.close()
                    }
                    job = lifecycleScope.launch { process(bitmap) }
                }

                override fun onError(exception: ImageCaptureException) {
                    busy = false
                    status = Replies.couldNotDoThat(lang)
                    feedback.say(status, autoSilent = false)
                }
            },
        )
    }

    private suspend fun process(bitmap: Bitmap) {
        try {
            if (mode == MODE_READ) readText(bitmap) else describe(bitmap)
        } finally {
            busy = false
        }
    }

    private suspend fun readText(bitmap: Bitmap) {
        status = if (lang == Lang.HI) "पढ़ रही हूँ…" else "Reading…"
        val image = InputImage.fromBitmap(bitmap, 0)
        val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val hindi = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        val text = try {
            val a = latin.process(image).await()?.text.orEmpty()
            val b = hindi.process(image).await()?.text.orEmpty()
            // The Hindi reader also reads English letters; keep whichever found more.
            if (b.count { it.isLetter() } >= a.count { it.isLetter() }) b else a
        } catch (e: Exception) {
            ""
        } finally {
            latin.close()
            hindi.close()
        }
        val spoken = text.replace(Regex("\\s*\\n\\s*"), ". ").trim()
        status = if (spoken.isBlank()) "${Replies.noTextFound(lang)} ${Replies.cameraTip(lang)}" else spoken
        feedback.say(status, autoSilent = false)
    }

    private suspend fun describe(bitmap: Bitmap) {
        status = if (lang == Lang.HI) "देख रही हूँ…" else "Looking…"
        feedback.say(Replies.brainLoading(lang), autoSilent = false)
        val file = withContext(Dispatchers.IO) {
            File(cacheDir, "scene.jpg").also { out ->
                out.outputStream().use { bitmap.scaledTo(SCENE_MAX_PX).compress(Bitmap.CompressFormat.JPEG, 88, it) }
            }
        }
        val answer = Brain.get(applicationContext).describeImage(file.absolutePath, Replies.scenePrompt(lang))
        file.delete()
        status = answer?.trim()?.ifBlank { null }?.let { Feedback.cleanForSpeech(it) } ?: Replies.brainError(lang)
        feedback.say(status, autoSilent = false)
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun ImageProxy.toUprightBitmap(): Bitmap {
        val raw = toBitmap()
        val degrees = imageInfo.rotationDegrees
        if (degrees == 0) return raw
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    }

    private fun Bitmap.scaledTo(maxSide: Int): Bitmap {
        val longest = maxOf(width, height)
        if (longest <= maxSide) return this
        val scale = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(this, (width * scale).toInt(), (height * scale).toInt(), true)
    }

    private suspend fun <T> Task<T>.await(): T? = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resume(null) }
        addOnCanceledListener { cont.resume(null) }
    }

    companion object {
        const val MODE_READ = "read"
        const val MODE_SCENE = "scene"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_LANG = "lang"
        private const val AUTO_SHOT_MS = 1800L
        private const val SCENE_MAX_PX = 896

        fun intent(context: Context, mode: String, lang: Lang): Intent =
            Intent(context, CameraActivity::class.java)
                .putExtra(EXTRA_MODE, mode)
                .putExtra(EXTRA_LANG, lang.name)
    }
}
