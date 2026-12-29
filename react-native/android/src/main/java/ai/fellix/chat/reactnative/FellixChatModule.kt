package ai.fellix.chat.reactnative

import ai.fellix.chat.ChatPush
import ai.fellix.chat.FellixAppearance
import ai.fellix.chat.FellixChat
import ai.fellix.chat.FellixChatException
import ai.fellix.chat.FellixDestination
import ai.fellix.chat.FellixLinkHandler
import ai.fellix.chat.FellixOptions
import ai.fellix.chat.FellixUnreadListener
import ai.fellix.chat.FellixUserJwtCallback
import ai.fellix.chat.FellixUserJwtProvider
import android.app.Application
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.LifecycleEventListener
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.UiThreadUtil
import java.util.UUID

class FellixChatModule(private val context: ReactApplicationContext) : NativeFellixChatSpec(context) {
    private val unread = FellixUnreadListener { count ->
        emitOnUnreadCountChange(Arguments.createMap().apply { putInt("count", count) })
    }
    private val links = FellixLinkHandler { uri ->
        emitOnLink(Arguments.createMap().apply { putString("url", uri.toString()) })
        true
    }

    private val questions = HashMap<String, FellixUserJwtCallback>()
    private val jwts = FellixUserJwtProvider { callback ->
        val id = UUID.randomUUID().toString()
        questions[id] = callback
        emitOnUserJwtNeeded(Arguments.createMap().apply { putString("id", id) })
    }

    private val front = object : LifecycleEventListener {
        override fun onHostResume() = openPressed()
        override fun onHostPause() = Unit
        override fun onHostDestroy() = Unit
    }

    init {
        ChatPush.holdsPresses = true
        context.addLifecycleEventListener(front)
    }

    /** The app's push library knows its own notifications only, so nobody hands over a press on one that [showPush] made. */
    private fun openPressed() {
        val activity = context.currentActivity ?: return
        val pressed = ChatPush.pressed ?: return
        try {
            FellixChat.handlePush(activity, pressed)
            ChatPush.pressed = null
        } catch (_: FellixChatException) {
            // Not configured yet: `configure` asks again.
        }
    }

    /** The JavaScript side went away, as it does on a reload. The chat itself stays. */
    override fun invalidate() {
        context.removeLifecycleEventListener(front)
        UiThreadUtil.runOnUiThread {
            FellixChat.removeUnreadListener(unread)
            if (FellixChat.linkHandler === links) FellixChat.linkHandler = null
            questions.values.forEach { it.onUserJwt(null) }
            questions.clear()
            try {
                FellixChat.setUserJwtProvider(null)
            } catch (_: FellixChatException) {
                // It was never configured, so nothing asks.
            }
        }
        super.invalidate()
    }

    override fun configure(key: String, options: ReadableMap, promise: Promise) = run(promise) {
        val given = options.toHashMap()
        val fallback = FellixOptions()
        FellixChat.configure(
            context.applicationContext as Application,
            key,
            FellixOptions(
                language = given["language"] as? String,
                appearance = appearance(given["appearance"] as? String),
                preloads = given["preloads"] as? Boolean ?: true,
                host = given["host"] as? String ?: fallback.host,
            ),
        )
        FellixChat.addUnreadListener(unread)
        context.currentActivity?.let(FellixChat::activityResumed)
        openPressed()
    }

    override fun login(userJwt: String, promise: Promise) = run(promise) { FellixChat.login(userJwt) }

    override fun logout(promise: Promise) = run(promise) { FellixChat.logout() }

    override fun setAttributes(attributes: ReadableMap, promise: Promise) =
        run(promise) { FellixChat.setAttributes(attributes.toHashMap()) }

    override fun track(name: String, promise: Promise) = run(promise) { FellixChat.track(name) }

    override fun setLanguage(language: String?, promise: Promise) = run(promise) { FellixChat.setLanguage(language) }

    override fun setAppearance(appearance: String, promise: Promise) =
        run(promise) { FellixChat.setAppearance(appearance(appearance)) }

    override fun present(destination: ReadableMap, promise: Promise) = run(promise) {
        val given = destination.toHashMap()
        val id = (given["id"] as? Number)?.toLong() ?: 0
        val place = when (given["view"]) {
            "help" -> FellixDestination.Help
            "booking" -> FellixDestination.Booking
            "conversation" -> FellixDestination.Conversation(id)
            "article" -> FellixDestination.Article(id)
            "composer" -> FellixDestination.Composer(given["text"] as? String ?: "")
            "button" -> FellixDestination.Button(given["key"] as? String ?: "", given["text"] as? String)
            else -> FellixDestination.Chat
        }
        FellixChat.present(context.currentActivity ?: context.applicationContext, place)
    }

    override fun dismiss(promise: Promise) = run(promise) { FellixChat.dismiss() }

    override fun setLauncherVisible(visible: Boolean, promise: Promise) = run(promise) { FellixChat.setLauncherVisible(visible) }

    override fun setLauncherBottomPadding(padding: Double, promise: Promise) =
        run(promise) { FellixChat.setLauncherBottomPadding(padding.toInt()) }

    override fun unreadCount(promise: Promise) {
        UiThreadUtil.runOnUiThread { promise.resolve(FellixChat.unreadCount) }
    }

    override fun setHandlesLinks(handles: Boolean, promise: Promise) =
        run(promise) { FellixChat.linkHandler = if (handles) links else null }

    override fun setProvidesUserJwt(provides: Boolean, promise: Promise) =
        run(promise) { FellixChat.setUserJwtProvider(if (provides) jwts else null) }

    override fun answerUserJwt(id: String, userJwt: String?, promise: Promise) =
        run(promise) { questions.remove(id)?.onUserJwt(userJwt) }

    override fun setPushToken(token: String, promise: Promise) = run(promise) { FellixChat.setPushToken(token) }

    override fun showPush(data: ReadableMap, title: String?, body: String?, promise: Promise) {
        val given = data.toHashMap().mapNotNull { (name, value) -> (value as? String)?.let { name to it } }.toMap()
        promise.resolve(FellixChat.showPush(given, title, body))
    }

    private fun appearance(name: String?) = when (name) {
        "light" -> FellixAppearance.LIGHT
        "dark" -> FellixAppearance.DARK
        else -> FellixAppearance.SYSTEM
    }

    private fun run(promise: Promise, work: () -> Unit) {
        UiThreadUtil.runOnUiThread {
            try {
                work()
                promise.resolve(null)
            } catch (error: FellixChatException) {
                promise.reject(error.code, error.message, error)
            } catch (error: RuntimeException) {
                promise.reject("unknown", error.message, error)
            }
        }
    }
}
