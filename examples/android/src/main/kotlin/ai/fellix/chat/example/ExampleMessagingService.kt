package ai.fellix.chat.example

import ai.fellix.chat.FellixChat
import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class ExampleMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = FellixChat.setPushToken(token)

    /** Firebase calls this while the app is open. While it is not, Firebase shows the push itself. */
    override fun onMessageReceived(message: RemoteMessage) {
        if (FellixChat.isFellixPush(message.data)) {
            FellixChat.showPush(message.data, message.notification?.title, message.notification?.body)
        }
    }
}

/** An app with the Google Services plugin has its FirebaseApp already, and asks for the token only. */
fun startFirebase(context: Context) {
    if (BuildConfig.FIREBASE_APPLICATIONID.isEmpty()) return
    FirebaseApp.initializeApp(
        context,
        FirebaseOptions.Builder()
            .setApiKey(BuildConfig.FIREBASE_APIKEY)
            .setApplicationId(BuildConfig.FIREBASE_APPLICATIONID)
            .setProjectId(BuildConfig.FIREBASE_PROJECTID)
            .setGcmSenderId(BuildConfig.FIREBASE_GCMSENDERID)
            .build(),
    )
    FirebaseMessaging.getInstance().token.addOnSuccessListener { FellixChat.setPushToken(it) }
}
