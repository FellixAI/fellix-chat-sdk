package ai.fellix.chat

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Takes the press on a notification of [ChatPush.show] for an app that cannot hand over its intents. React Native drops
 * the one that starts the app again: it comes before the JavaScript side is there. This keeps it and starts the app.
 */
internal class PressActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ChatPush.pressed = intent
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)) }
        finish()
    }
}
