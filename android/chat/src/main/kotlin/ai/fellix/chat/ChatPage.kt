package ai.fellix.chat

import android.net.Uri
import org.json.JSONException
import org.json.JSONObject

/** The page the web view opens, and what the two say to each other (`docs/app-bridge.md`). */
internal object ChatPage {
    const val BRIDGE = "FellixNative"
    private val KEY = Regex("[A-Za-z0-9_-]+")
    private val UNOPENABLE = setOf("javascript", "file", "data", "about", "blob", "content", "intent")

    fun isKey(value: String): Boolean = KEY.matches(value)

    fun url(host: String, key: String, app: String): String =
        Uri.parse(host).buildUpon().appendPath("app")
            .appendQueryParameter("k", key)
            .appendQueryParameter("platform", "android")
            .appendQueryParameter("sdk", BuildConfig.SDK_VERSION)
            .appendQueryParameter("app", app)
            .build().toString()

    /** The scheme, the host and the port, which together say who a page is. */
    fun origin(url: Uri): String {
        val scheme = url.scheme.orEmpty().lowercase()
        val host = url.host.orEmpty().lowercase()
        val port = url.port
        val standard = port == -1 || (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
        return if (standard) "$scheme://$host" else "$scheme://$host:$port"
    }

    /** A link that leaves the chat goes to the app or the system; one that names code or a local file goes nowhere. */
    fun opensOutside(url: Uri): Boolean = !url.scheme.isNullOrEmpty() && url.scheme?.lowercase() !in UNOPENABLE

    fun script(command: JSONObject): String {
        // U+2028 and U+2029 end a line in older JavaScript, though JSON leaves them bare.
        val json = command.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
        return "window.FellixApp&&window.FellixApp.receive($json)"
    }
}

internal data class ChatInsets(val top: Int = 0, val right: Int = 0, val bottom: Int = 0, val left: Int = 0) {
    fun json(): JSONObject = JSONObject().put("top", top).put("right", right).put("bottom", bottom).put("left", left)
}

internal object ChatCommand {
    fun boot(
        jwt: String?,
        attributes: Map<String, Any?>,
        language: String,
        scheme: String?,
        open: Boolean,
        destination: FellixDestination?,
        insets: ChatInsets,
        reset: Boolean,
        pushToken: String? = null,
        signOut: String? = null,
    ): JSONObject =
        JSONObject().put("type", "boot").put("attributes", scalars(attributes)).put("language", language).put("open", open)
            .put("insets", insets.json())
            .apply {
                if (jwt != null) put("jwt", jwt)
                if (scheme != null) put("scheme", scheme)
                if (destination != null) put("target", target(destination))
                if (pushToken != null) put("push", ChatPush.command(pushToken))
                if (reset) put("reset", true)
                if (signOut != null) put("sign_out", signOut)
            }

    fun identify(jwt: String?): JSONObject = JSONObject().put("type", "identify").put("jwt", jwt ?: JSONObject.NULL)

    fun attributes(given: Map<String, Any?>): JSONObject = JSONObject().put("type", "attributes").put("attributes", scalars(given))

    fun context(language: String, scheme: String?): JSONObject =
        JSONObject().put("type", "context").put("language", language).put("scheme", scheme ?: JSONObject.NULL)

    fun track(id: String, name: String): JSONObject = JSONObject().put("type", "track").put("id", id).put("name", name)

    fun visibility(open: Boolean): JSONObject = JSONObject().put("type", "visibility").put("open", open)

    fun insets(insets: ChatInsets): JSONObject = JSONObject().put("type", "insets").put("insets", insets.json())

    fun go(destination: FellixDestination): JSONObject = JSONObject().put("type", "go").put("target", target(destination))

    fun push(token: String): JSONObject = JSONObject().put("type", "push").put("push", ChatPush.command(token))

    fun proof(challenge: String, proof: String?): JSONObject =
        JSONObject().put("type", "proof").put("challenge", challenge).put("proof", proof ?: JSONObject.NULL)

    fun logout(signOut: String): JSONObject = JSONObject().put("type", "logout").put("sign_out", signOut)

    fun target(destination: FellixDestination): JSONObject =
        when (destination) {
            FellixDestination.Chat -> JSONObject().put("view", "chat")
            FellixDestination.Help -> JSONObject().put("view", "help")
            FellixDestination.Booking -> JSONObject().put("view", "schedule")
            is FellixDestination.Conversation -> JSONObject().put("conversation_id", destination.id)
            is FellixDestination.Article -> JSONObject().put("article_id", destination.id)
            is FellixDestination.Composer -> JSONObject().put("view", "chat").put("text", destination.text)
            is FellixDestination.Button -> JSONObject().put("button", destination.key).putOpt("text", destination.text)
        }

    fun scalars(attributes: Map<String, Any?>): JSONObject {
        val body = JSONObject()
        for ((name, value) in attributes) {
            when (value) {
                is String, is Boolean, is Int, is Long -> body.put(name, value)
                is Number -> if (value.toDouble().isFinite()) body.put(name, value.toDouble())
            }
        }
        return body
    }
}

internal sealed interface ChatEvent {
    data object Loaded : ChatEvent
    data object Ready : ChatEvent
    data class Unread(val count: Int) : ChatEvent
    data object Close : ChatEvent
    data object TokenNeeded : ChatEvent
    data class Tracked(val id: String) : ChatEvent
    data class SignedOut(val id: String) : ChatEvent
    data class File(val name: String, val mime: String, val text: String) : ChatEvent
    data class ProofNeeded(val challenge: String, val projectNumber: String?) : ChatEvent

    companion object {
        /** Null for an event a later page may send that this version does not know. */
        fun read(json: String?): ChatEvent? {
            val body = try {
                JSONObject(json ?: return null)
            } catch (_: JSONException) {
                return null
            }
            return when (body.optString("type")) {
                "loaded" -> Loaded
                "ready" -> Ready
                "unread" -> Unread(body.optInt("count").coerceAtLeast(0))
                "close" -> Close
                "token_needed" -> TokenNeeded
                "signed_out" -> SignedOut(body.optString("id"))
                "tracked" -> body.optString("id").takeIf { it.isNotEmpty() }?.let(::Tracked)
                "file" -> {
                    val name = body.optString("name").substringAfterLast('/')
                    if (name.isEmpty() || name == "..") null else File(name, body.optString("mime"), body.optString("text"))
                }
                "proof_needed" -> body.optString("challenge").takeIf { it.isNotEmpty() }
                    ?.let { ProofNeeded(it, body.optString("play_project_number").ifEmpty { null }) }
                else -> null
            }
        }
    }
}
