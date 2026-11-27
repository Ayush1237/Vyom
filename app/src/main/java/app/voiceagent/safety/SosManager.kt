package app.voiceagent.safety

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.settings.TrustedContact
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume

/**
 * Emergency SOS. Sends an SMS with a map link to your location and your battery level to every
 * trusted contact, calls the first one, then keeps sending location updates every few minutes
 * until you say "I am safe". SMS needs only phone signal, no internet.
 */
class SosManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val settings = SettingsRepository(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var updates: Job? = null

    val isActive: Boolean get() = updates?.isActive == true

    sealed interface Result {
        data class Sent(val contacts: Int) : Result
        data object NoContacts : Result
        data object NeedPermission : Result
    }

    fun hasPermissions(): Boolean =
        granted(Manifest.permission.SEND_SMS) && granted(Manifest.permission.ACCESS_FINE_LOCATION)

    suspend fun start(): Result {
        val contacts = settings.sosContacts.first()
        if (contacts.isEmpty()) return Result.NoContacts
        if (!granted(Manifest.permission.SEND_SMS)) return Result.NeedPermission
        val location = currentLocation()
        sendAll(contacts, message(location, first = true))
        callFirst(contacts.first())
        updates?.cancel()
        updates = scope.launch {
            repeat(UPDATE_COUNT) {
                delay(UPDATE_EVERY_MS)
                sendAll(contacts, message(currentLocation(), first = false))
            }
        }
        return Result.Sent(contacts.size)
    }

    /** Stops updates and tells everyone you are safe. Returns false if no SOS was running. */
    suspend fun stop(): Boolean {
        val wasActive = isActive
        updates?.cancel()
        updates = null
        if (!wasActive) return false
        val contacts = settings.sosContacts.first()
        sendAll(contacts, "Vyom: I am safe now. Thank you. (sent at ${now()})")
        return true
    }

    private fun message(location: Location?, first: Boolean): String {
        val where = location?.let {
            "Location: https://maps.google.com/?q=${"%.6f".format(it.latitude)},${"%.6f".format(it.longitude)} (about ${it.accuracy.toInt()} m)"
        } ?: "Location: not available right now"
        val battery = appContext.getSystemService(BatteryManager::class.java)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val head = if (first) "SOS from Vyom: I need help, please call me." else "SOS update:"
        return "$head $where. Battery $battery%. Time ${now()}."
    }

    private fun sendAll(contacts: List<TrustedContact>, text: String) {
        val sms = smsManager() ?: return
        val parts = sms.divideMessage(text)
        for (contact in contacts) {
            try {
                sms.sendMultipartTextMessage(contact.number, null, parts, null, null)
            } catch (e: Exception) {
                // Try the next contact.
            }
        }
    }

    private fun callFirst(contact: TrustedContact) {
        if (!granted(Manifest.permission.CALL_PHONE)) return
        try {
            appContext.startActivity(
                Intent(Intent.ACTION_CALL, Uri.parse("tel:${contact.number}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: Exception) {
            // Calling is a bonus; the SMS already went out.
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Location? {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION) && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        val manager = appContext.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && providers.isNotEmpty()) {
            // Ask every provider at once and take the first fix, but never hold up the SOS for long.
            val fresh = withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signals = providers.map { android.os.CancellationSignal() }
                    var pending = providers.size
                    cont.invokeOnCancellation { signals.forEach { it.cancel() } }
                    providers.forEachIndexed { i, provider ->
                        manager.getCurrentLocation(provider, signals[i], appContext.mainExecutor) { location ->
                            pending--
                            if (!cont.isActive) return@getCurrentLocation
                            if (location != null) {
                                signals.forEach { it.cancel() }
                                cont.resume(location)
                            } else if (pending == 0) {
                                cont.resume(null)
                            }
                        }
                    }
                }
            }
            if (fresh != null) return fresh
        }
        return providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    private fun smsManager(): SmsManager? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private fun now() = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))

    companion object {
        private const val UPDATE_EVERY_MS = 5 * 60 * 1000L
        private const val UPDATE_COUNT = 6
        private const val LOCATION_TIMEOUT_MS = 8_000L

        @Volatile
        private var instance: SosManager? = null

        fun get(context: Context): SosManager =
            instance ?: synchronized(this) {
                instance ?: SosManager(context.applicationContext).also { instance = it }
            }
    }
}
