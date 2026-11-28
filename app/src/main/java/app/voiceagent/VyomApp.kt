package app.voiceagent

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import app.voiceagent.safety.PaymentGuard
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class VyomApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        PaymentGuard.restore(this)
    }
}

/**
 * Keeps the last few crashes and serious errors on the phone, so a problem can be fixed. Nothing is
 * sent anywhere: the user can share the report themselves from Settings. It holds no messages,
 * contacts or recordings, only where in the app the problem happened.
 */
object CrashLog {
    private const val FILE = "problems.txt"
    private const val MAX_CHARS = 60_000

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                write(app, "CRASH in ${thread.name}", error)
            } catch (ignored: Throwable) {
                // Never make a crash worse.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Notes an error that was handled but should not happen. */
    fun note(context: Context, what: String, error: Throwable? = null) {
        try {
            write(context.applicationContext, what, error)
        } catch (ignored: Throwable) {
            // Logging is best effort.
        }
    }

    fun read(context: Context): String = file(context).takeIf { it.exists() }?.readText().orEmpty()

    fun clear(context: Context) {
        file(context).delete()
    }

    /** A share sheet with the report, for the user to send if they want. */
    fun shareIntent(context: Context): Intent {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val body = buildString {
            append("Vyom ").append(info.versionName).append('\n')
            append("Phone: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n\n")
            append(read(context).ifBlank { "No problems recorded." })
        }
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Vyom problem report")
                .putExtra(Intent.EXTRA_TEXT, body),
            "Share problem report",
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun write(context: Context, what: String, error: Throwable?) {
        val trace = error?.let {
            val out = StringWriter()
            it.printStackTrace(PrintWriter(out))
            out.toString().lines().take(30).joinToString("\n")
        }.orEmpty()
        val entry = "=== ${LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)} · $what\n$trace\n"
        val f = file(context)
        val text = (if (f.exists()) f.readText() else "") + entry
        f.writeText(if (text.length > MAX_CHARS) text.takeLast(MAX_CHARS) else text)
    }

    private fun file(context: Context) = File(context.filesDir, FILE)
}
