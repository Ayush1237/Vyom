package app.voiceagent.skills

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import app.voiceagent.service.PhoneControlService

/**
 * WhatsApp actions. WhatsApp has no public API, so the chat is opened with WhatsApp's own
 * links and share screen, and the Send button is pressed through phone control.
 */
class WhatsAppSkill(context: Context) {
    private val appContext = context.applicationContext

    fun packageName(): String? = PACKAGES.firstOrNull { isInstalled(it) }

    fun openChat(contact: Contact): Boolean {
        val pkg = packageName() ?: return false
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=${contact.internationalDigits}")
        return start(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))
    }

    suspend fun sendText(contact: Contact, text: String): Boolean {
        val pkg = packageName() ?: return false
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=${contact.internationalDigits}&text=${Uri.encode(text)}")
        if (!start(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))) return false
        val control = PhoneControlService.instance ?: return false
        return control.waitAndTap(SEND_LABELS, SEND_IDS, pkg, timeoutMs = 8000)
    }

    suspend fun sendFile(contact: Contact, file: FoundFile): Boolean {
        val pkg = packageName() ?: return false
        val intent = Intent(Intent.ACTION_SEND)
            .setType(file.mime)
            .putExtra(Intent.EXTRA_STREAM, file.uri)
            .putExtra("jid", "${contact.internationalDigits}@s.whatsapp.net")
            .setPackage(pkg)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (!start(intent)) return false
        val control = PhoneControlService.instance ?: return false
        if (control.waitAndTap(SEND_LABELS, SEND_IDS, pkg, timeoutMs = 6000)) return true
        // Older WhatsApp versions ignore the contact and show the "Send to" list instead.
        if (!control.waitAndTap(listOf(contact.name), emptyList(), pkg, timeoutMs = 3000, exact = true)) return false
        return control.waitAndTap(SEND_LABELS, SEND_IDS, pkg, timeoutMs = 6000)
    }

    private fun start(intent: Intent): Boolean = try {
        appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    private fun isInstalled(pkg: String): Boolean = try {
        appContext.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    companion object {
        val PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
        val SEND_LABELS = listOf("Send", "भेजें", "भेजो")
        val SEND_IDS = listOf("com.whatsapp:id/send", "com.whatsapp.w4b:id/send")
    }
}
