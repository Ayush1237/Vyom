package app.voiceagent.skills

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import app.voiceagent.core.CommandRouter
import app.voiceagent.core.Phonetic
import java.io.File

data class FoundFile(val file: File, val uri: Uri, val mime: String) {
    val name: String get() = file.name
}

/**
 * Finds a file on the phone by its spoken name, e.g. "xyz.pdf" or just "xyz".
 * Needs "All files access", which the user grants once in Settings.
 */
class FileFinder(context: Context) {
    private val appContext = context.applicationContext

    fun hasAccess(): Boolean = Environment.isExternalStorageManager()

    fun find(spokenName: String): FoundFile? {
        if (!hasAccess()) return null
        var wanted = spokenName.trim().lowercase()
        // "xyz pdf" (spoken) -> "xyz.pdf"
        val words = wanted.split(' ')
        if ('.' !in wanted && words.size > 1 && words.last() in CommandRouter.FILE_EXTENSIONS) {
            wanted = words.dropLast(1).joinToString(" ") + "." + words.last()
        }
        val base = wanted.substringBeforeLast('.').trim()
        val extension = wanted.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 5 }
        if (base.isEmpty()) return null

        val candidates = mutableListOf<File>()
        val root = Environment.getExternalStorageDirectory()
        appContext.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH),
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf("%${base.replace(' ', '%')}%"),
            "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
        )?.use { c ->
            while (c.moveToNext() && candidates.size < 50) {
                val name = c.getString(0) ?: continue
                val relative = c.getString(1) ?: continue
                val file = File(root, relative + name)
                if (file.isFile) candidates += file
            }
        }
        if (candidates.isEmpty()) candidates += walk(listOf("Download", "Documents", "DCIM", "Pictures"), base)

        val ranked = candidates.filter { extension == null || it.extension.equals(extension, ignoreCase = true) }
            .ifEmpty { candidates }
        val best = ranked.firstOrNull { it.nameWithoutExtension.equals(base, ignoreCase = true) }
            ?: Phonetic.best(base, ranked, minScore = 0.6) { it.nameWithoutExtension }
            ?: return null
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.files", best)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(best.extension.lowercase()) ?: "*/*"
        return FoundFile(best, uri, mime)
    }

    private fun walk(folders: List<String>, base: String): List<File> {
        val root = Environment.getExternalStorageDirectory()
        return folders.flatMap { folder ->
            File(root, folder).walkTopDown().maxDepth(4)
                .filter { it.isFile && it.name.lowercase().contains(base) }
                .take(20)
                .toList()
        }
    }
}
