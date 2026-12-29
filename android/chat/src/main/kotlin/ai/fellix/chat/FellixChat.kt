package ai.fellix.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper

/** Where the chat opens. */
public sealed interface FellixDestination {
    /** The conversation the person is in, or a new one. */
    public data object Chat : FellixDestination

    /** The help centre. */
    public data object Help : FellixDestination

    /** The booking calendar. */
    public data object Booking : FellixDestination
    public data class Conversation(val id: Long) : FellixDestination
    public data class Article(val id: Long) : FellixDestination

    /** The message box with this text in it. The person sends it; the SDK never does. */
    public data class Composer(val text: String) : FellixDestination

    /**
     * Presses the chat button with this key, as its button on your website does: the button's message is sent, or [text]
     * in its place. A key the chat does not have only opens the chat.
     */
    public data class Button @JvmOverloads constructor(val key: String, val text: String? = null) : FellixDestination
}

public enum class FellixAppearance {
    /** Follows the phone. */
    SYSTEM,
    LIGHT,
    DARK,
}

public class FellixOptions
@JvmOverloads
constructor(
    /** The chat's language as a tag ("tr", "pt-BR"). Null follows the app's own language. */
    public val language: String? = null,
    public val appearance: FellixAppearance = FellixAppearance.SYSTEM,
    /**
     * Loads the chat soon after the app's first screen, so it opens at once and the unread count is known. Off, it loads on the
     * first [FellixChat.present], and the unread count stays 0 until then.
     */
    public val preloads: Boolean = true,
    /** Fellix's own address. Changed only to test against another environment. */
    public val host: String = "https://widget.fellix.ai",
)

/** [code] is the same as in the iOS and React Native packages. */
public class FellixChatException internal constructor(public val code: String, message: String) : IllegalStateException(message)

public fun interface FellixUnreadListener {
    public fun onUnreadCountChanged(count: Int)
}

public fun interface FellixUserJwtCallback {
    /** Null when there is no token. From any thread. */
    public fun onUserJwt(userJwt: String?)
}

public fun interface FellixUserJwtProvider {
    public fun provideUserJwt(callback: FellixUserJwtCallback)
}

public fun interface FellixLinkHandler {
    /** Return true when the app opened the link itself. */
    public fun onLink(uri: Uri): Boolean
}

/**
 * The Fellix chat inside your app. Call it on the main thread, except [setPushToken], [isFellixPush] and [showPush].
 *
 *     FellixChat.configure(application, "wc_pk_…")
 *     FellixChat.login(tokenFromYourServer)
 *     FellixChat.present(activity)
 */
public object FellixChat {
    // The session holds the application context only.
    @SuppressLint("StaticFieldLeak")
    internal var session: ChatSession? = null

    private val listeners = LinkedHashSet<FellixUnreadListener>()

    /** Asked before a link of the chat opens outside the app. */
    @JvmStatic public var linkHandler: FellixLinkHandler? = null

    /** Replies the person has not seen. It is live while the app runs and the chat is loaded. */
    @JvmStatic public val unreadCount: Int get() = session?.unread ?: 0

    @JvmStatic public val isPresented: Boolean get() = session?.isPresented ?: false

    /** Call once, when the app starts. A second call with the same key changes nothing; another key starts over. */
    @JvmStatic
    @JvmOverloads
    public fun configure(application: Application, key: String, options: FellixOptions = FellixOptions()) {
        requireMain()
        val trimmed = key.trim()
        if (!ChatPage.isKey(trimmed)) throw FellixChatException("invalid_key", "The Fellix channel key is not valid.")
        if (session?.key == trimmed) return
        session?.end()
        session = ChatSession(application, trimmed, options, ::tell).also { it.preload() }
    }

    /**
     * Names the person with a token your server signed with the channel's identity secret. Call it on each start of the
     * app while the person is signed in: the SDK does not keep the token.
     */
    @JvmStatic public fun login(userJwt: String): Unit = configured().login(userJwt)

    /**
     * Asked for a new token when Fellix refuses the one from [login], as it does once it ran out in an app that stays open
     * for days. Answer null when there is none.
     */
    @JvmStatic
    public fun setUserJwtProvider(provider: FellixUserJwtProvider?) {
        configured().jwtProvider = provider
    }

    /** The person signed out: their conversation leaves this device, and the next person starts a new one. */
    @JvmStatic public fun logout(): Unit = configured().logout()

    /**
     * Adds to what the team sees beside the person: text, numbers and booleans. These are the app's claims; what must
     * be trusted goes in the token.
     */
    @JvmStatic public fun setAttributes(attributes: Map<String, Any?>): Unit = configured().merge(attributes)

    /** Records something the person did, for targeting rules and analytics. */
    @JvmStatic public fun track(name: String): Unit = configured().track(name)

    @JvmStatic public fun setLanguage(language: String?): Unit = configured().setLanguage(language)

    @JvmStatic public fun setAppearance(appearance: FellixAppearance): Unit = configured().setAppearance(appearance)

    /** Opens the chat over the current screen, or moves an open chat to [destination]. */
    @JvmStatic
    @JvmOverloads
    public fun present(context: Context, destination: FellixDestination = FellixDestination.Chat): Unit =
        configured().present(context, destination)

    /**
     * The phone's Firebase token. Give it on each start after [configure], and from `onNewToken`: replies then reach the
     * person as a notification while the app is closed. Upload your Firebase key in Fellix first. Call it on any thread;
     * off the main thread, a token given before [configure] is passed over.
     */
    @JvmStatic
    public fun setPushToken(firebaseToken: String) {
        val token = firebaseToken.trim()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            val session = configured()
            if (token.isNotEmpty()) session.setPushToken(token)
        } else if (token.isNotEmpty()) {
            Handler(Looper.getMainLooper()).post { session?.setPushToken(token) }
        }
    }

    /** Whether a push is the chat's, for an app that takes pushes of its own: the `data` of a `RemoteMessage`. */
    @JvmStatic public fun isFellixPush(data: Map<String, String>): Boolean = ChatPush.isOurs(data)

    /**
     * Shows a push that came while the app was open, which Firebase leaves to the app. Call it from `onMessageReceived`,
     * on any thread. False, and nothing happens, when the push is not the chat's.
     */
    @JvmStatic
    public fun showPush(data: Map<String, String>, title: String?, body: String?): Boolean {
        if (!ChatPush.isOurs(data)) return false
        Handler(Looper.getMainLooper()).post { session?.showPush(data, title, body) }
        return true
    }

    /**
     * Opens the conversation of the notification the person pressed. Call it with the activity's intent, in `onCreate` when
     * there is no saved state, and in `onNewIntent`. False, and nothing happens, when the intent is not the chat's.
     */
    @JvmStatic
    public fun handlePush(context: Context, intent: Intent?): Boolean {
        val session = configured()
        session.present(context, ChatPush.take(intent) ?: return false)
        return true
    }

    @JvmStatic
    public fun dismiss() {
        session?.dismiss()
    }

    /** Shows or hides a round chat button above every screen. Hidden until this asks for it. */
    @JvmStatic public fun setLauncherVisible(visible: Boolean): Unit = configured().launcher.setVisible(visible)

    /** Lifts the launcher off the bottom, for a navigation bar. In dp. */
    @JvmStatic public fun setLauncherBottomPadding(dp: Int): Unit = configured().launcher.setBottomPadding(dp)

    /**
     * For a library that starts after the first activity, such as React Native: names the activity on screen, so the
     * launcher can show at once.
     */
    @JvmStatic
    public fun activityResumed(activity: Activity) {
        session?.launcher?.onActivityResumed(activity)
    }

    @JvmStatic
    public fun addUnreadListener(listener: FellixUnreadListener) {
        listeners.add(listener)
    }

    @JvmStatic
    public fun removeUnreadListener(listener: FellixUnreadListener) {
        listeners.remove(listener)
    }

    private fun tell(count: Int) = listeners.toList().forEach { it.onUnreadCountChanged(count) }

    private fun configured(): ChatSession {
        requireMain()
        return session ?: throw FellixChatException("not_configured", "Call FellixChat.configure(application, key) first.")
    }

    private fun requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw FellixChatException("wrong_thread", "Call FellixChat on the main thread.")
        }
    }
}
