package ai.fellix.chat

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject

/** Replies as notifications. Firebase shows them while the app is closed; [show] does while it is open. */
internal object ChatPush {
    /** The server names both on each push, so Firebase's notifications and ours replace and clear each other. */
    const val CHANNEL = "fellix_chat"
    private const val TAG_PREFIX = "fellix-"
    private const val MARK = "fellix"
    private const val CONVERSATION = "conversation_id"
    private const val FIREBASE_ICON = "com.google.firebase.messaging.default_notification_icon"
    private const val FIREBASE_COLOR = "com.google.firebase.messaging.default_notification_color"

    /** Whether [PressActivity] takes the presses. */
    var holdsPresses = false

    /** The press that waits for the app. One that waited behind a sign-in screen for long opens nothing any more. */
    var pressed: Intent? = null
        get() = field.takeIf { SystemClock.elapsedRealtime() - pressedAt < PRESS_LIFE_MS }
        set(value) {
            field = value
            pressedAt = SystemClock.elapsedRealtime()
        }
    private var pressedAt = 0L
    private const val PRESS_LIFE_MS = 10 * 60_000L

    fun isOurs(data: Map<String, String>): Boolean = data[MARK] == "chat"

    fun isOurs(intent: Intent): Boolean = text(intent, MARK) == "chat"

    fun destination(conversation: String?): FellixDestination =
        conversation?.toLongOrNull()?.takeIf { it > 0 }?.let(FellixDestination::Conversation) ?: FellixDestination.Chat

    /** Null for an intent that is not a pressed push of ours, or one that was answered already. */
    fun take(intent: Intent?): FellixDestination? {
        if (intent == null || !isOurs(intent)) return null
        val destination = destination(text(intent, CONVERSATION))
        // The activity keeps its intent, and is made again when the phone turns.
        intent.removeExtra(MARK)
        // Opened from the recent apps, the activity gets the intent it was first started with.
        return destination.takeIf { intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 }
    }

    /** Another app can start the activity, with extras this one cannot read. */
    private fun text(intent: Intent, name: String): String? =
        try {
            intent.getStringExtra(name)
        } catch (_: RuntimeException) {
            null
        }

    fun command(token: String): JSONObject = JSONObject().put("provider", "fcm").put("token", token)

    /** Firebase puts a push in this channel, and in one of its own when it is not there. */
    fun makeChannel(context: Context, name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        manager(context).createNotificationChannel(NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_HIGH))
    }

    /** The app asks the person for the permission; without it nothing shows. */
    @SuppressLint("MissingPermission")
    fun show(context: Context, data: Map<String, String>, title: String?, body: String?) {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        val conversation = data[CONVERSATION].orEmpty()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val intent = if (holdsPresses) Intent(context, PressActivity::class.java) else launch
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MARK, "chat").putExtra(CONVERSATION, conversation)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val press = PendingIntent.getActivity(context, (TAG_PREFIX + conversation).hashCode(), intent, flags)
        val app = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        val meta = app.metaData ?: Bundle.EMPTY
        // Android 8.0 cannot draw an adaptive icon in its status bar, and the phone's whole interface stops.
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(meta.getInt(FIREBASE_ICON).takeIf { it != 0 } ?: app.icon.takeIf { it != 0 && Build.VERSION.SDK_INT != Build.VERSION_CODES.O } ?: R.drawable.fellix_chat_bubble)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(press)
        meta.getInt(FIREBASE_COLOR).takeIf { it != 0 }?.let { builder.color = context.getColor(it) }
        notifications.notify(TAG_PREFIX + conversation, 0, builder.build())
    }

    /** What the person now reads in the chat need not wait in the drawer. */
    fun clear(context: Context) {
        val manager = manager(context)
        for (shown in manager.activeNotifications) {
            if (shown.tag?.startsWith(TAG_PREFIX) == true) manager.cancel(shown.tag, shown.id)
        }
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
}
