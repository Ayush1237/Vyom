package app.voiceagent.brain

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import java.io.File

/** What the brain download is doing right now. */
sealed interface ModelState {
    data object Missing : ModelState
    data class Downloading(val percent: Int, val waitingForWifi: Boolean) : ModelState
    data object Ready : ModelState
    data class Failed(val reason: String) : ModelState
}

/**
 * Downloads and keeps the offline brain (an on-device language model, about 2.6 GB).
 * Uses Android's own download manager: it survives app restarts, resumes after network drops
 * and shows progress in the notification bar. The file lives in the app's private storage and
 * is removed when the app is uninstalled.
 */
class ModelStore(context: Context) {
    private val appContext = context.applicationContext
    private val downloads = appContext.getSystemService(DownloadManager::class.java)
    private val prefs = appContext.getSharedPreferences("brain_model", Context.MODE_PRIVATE)

    val file: File
        get() = File(appContext.getExternalFilesDir(DIR), MODEL.fileName)

    fun isReady(): Boolean = state() == ModelState.Ready

    fun state(): ModelState {
        val id = prefs.getLong(KEY_ID, -1L)
        if (id == -1L) return if (looksComplete()) ModelState.Ready else ModelState.Missing
        downloads.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) {
                forget()
                return if (looksComplete()) ModelState.Ready else ModelState.Missing
            }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            val percent = if (total > 0) (done * 100 / total).toInt() else 0
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    forget()
                    if (looksComplete()) ModelState.Ready else ModelState.Failed("The file looks incomplete. Please download again.")
                }
                DownloadManager.STATUS_FAILED -> {
                    forget()
                    ModelState.Failed("Download failed (code $reason). Please try again.")
                }
                DownloadManager.STATUS_PAUSED ->
                    ModelState.Downloading(percent, waitingForWifi = reason == DownloadManager.PAUSED_QUEUED_FOR_WIFI)
                else -> ModelState.Downloading(percent, waitingForWifi = false)
            }
        }
        return ModelState.Missing
    }

    /**
     * Starts the download. [mobileDataOk] = false waits for Wi-Fi.
     * Does nothing if the brain is already downloaded or downloading, so it can never wipe a finished brain.
     */
    fun download(mobileDataOk: Boolean) {
        when (state()) {
            ModelState.Ready, is ModelState.Downloading -> return
            else -> Unit
        }
        cancel()
        file.delete()
        val request = DownloadManager.Request(Uri.parse(MODEL.url))
            .setTitle("Assistant offline brain")
            .setDescription("${MODEL.name}, about ${MODEL.sizeGb} GB")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(appContext, DIR, MODEL.fileName)
            .setAllowedOverMetered(mobileDataOk)
            .setAllowedOverRoaming(false)
        prefs.edit { putLong(KEY_ID, downloads.enqueue(request)) }
    }

    /** Stops a download in progress. A finished brain is never touched. */
    fun cancel() {
        val id = prefs.getLong(KEY_ID, -1L)
        if (id != -1L && state() is ModelState.Downloading) downloads.remove(id)
        forget()
    }

    /** Removes the brain (only when the user confirms Delete). */
    fun delete() {
        val id = prefs.getLong(KEY_ID, -1L)
        if (id != -1L) downloads.remove(id)
        forget()
        file.delete()
    }

    private fun forget() = prefs.edit { remove(KEY_ID) }

    private fun looksComplete(): Boolean = file.exists() && file.length() >= MODEL.minBytes

    data class ModelInfo(val name: String, val fileName: String, val url: String, val sizeGb: String, val minBytes: Long)

    companion object {
        private const val DIR = "models"
        private const val KEY_ID = "download_id"

        /** Gemma 4 E2B (Apache 2.0): strong Hindi and English, built for phones. */
        val MODEL = ModelInfo(
            name = "Gemma 4 E2B",
            fileName = "gemma-4-E2B-it.litertlm",
            url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            sizeGb = "2.6",
            minBytes = 1_500_000_000L,
        )
    }
}
