package app.voiceagent.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import app.voiceagent.MainActivity

/** "Talk" tile in Quick Settings: one tap to start listening. */
class TalkTileService : TileService() {

    override fun onClick() {
        super.onClick()
        val service = AssistantService.instance
        if (service != null) {
            service.listenNow()
            return
        }
        // Assistant is off: open the app so the user can switch it on.
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
