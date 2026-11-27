package app.voiceagent.wake

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/** State of the small always-on listening model used for "Hey Vyom". */
sealed interface WakeModelState {
    data object Missing : WakeModelState
    data class Downloading(val percent: Int) : WakeModelState
    data object Unpacking : WakeModelState
    data object Ready : WakeModelState
    data class Failed(val reason: String) : WakeModelState
}

/**
 * Downloads (once, about 42 MB) and unpacks the small offline Hindi speech model that listens
 * for the wake word. It understands "हे व्योम", "suno babu" and other Hindi/Hinglish phrases.
 */
class WakeModelStore(context: Context) {
    private val appContext = context.applicationContext
    private val downloads = appContext.getSystemService(DownloadManager::class.java)
    private val prefs = appContext.getSharedPreferences("wake_model", Context.MODE_PRIVATE)

    val modelDir: File get() = File(appContext.filesDir, "wake/$MODEL_NAME")
    private val zipFile: File get() = File(appContext.getExternalFilesDir("models"), "$MODEL_NAME.zip")

    fun isReady(): Boolean = File(modelDir, "am/final.mdl").exists() && File(modelDir, "conf/mfcc.conf").exists()

    /** Current state; unpacks a finished download (call from a background thread). */
    suspend fun state(): WakeModelState {
        if (isReady()) return WakeModelState.Ready
        val id = prefs.getLong(KEY_ID, -1L)
        if (id == -1L) return if (zipFile.exists()) unpack() else WakeModelState.Missing
        downloads.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) {
                forget()
                return WakeModelState.Missing
            }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    forget()
                    unpack()
                }
                DownloadManager.STATUS_FAILED -> {
                    forget()
                    WakeModelState.Failed("Download failed. Please try again.")
                }
                else -> WakeModelState.Downloading(if (total > 0) (done * 100 / total).toInt() else 0)
            }
        }
        return WakeModelState.Missing
    }

    fun download() {
        if (isReady() || prefs.getLong(KEY_ID, -1L) != -1L) return
        zipFile.delete()
        val request = DownloadManager.Request(Uri.parse(URL))
            .setTitle("Vyom wake word")
            .setDescription("Offline listening model, about 42 MB")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(appContext, "models", "$MODEL_NAME.zip")
        prefs.edit { putLong(KEY_ID, downloads.enqueue(request)) }
    }

    private suspend fun unpack(): WakeModelState = withContext(Dispatchers.IO) {
        try {
            val root = File(appContext.filesDir, "wake").canonicalFile
            root.mkdirs()
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val target = File(root, entry.name).canonicalFile
                    // Never write outside our folder (zip-slip protection).
                    if (!target.path.startsWith(root.path + File.separator)) throw SecurityException("Bad zip entry")
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { zip.copyTo(it) }
                    }
                    entry = zip.nextEntry
                }
            }
            zipFile.delete()
            if (isReady()) WakeModelState.Ready else WakeModelState.Failed("The model files look incomplete.")
        } catch (e: Exception) {
            zipFile.delete()
            WakeModelState.Failed("Couldn't unpack the model. Please download again.")
        }
    }

    private fun forget() = prefs.edit { remove(KEY_ID) }

    companion object {
        const val MODEL_NAME = "vosk-model-small-hi-0.22"
        const val URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
        private const val KEY_ID = "download_id"
    }
}
