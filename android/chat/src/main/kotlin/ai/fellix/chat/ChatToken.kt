package ai.fellix.chat

import android.util.Base64
import org.json.JSONException
import org.json.JSONObject

/** What a person's token says, read without checking it: the server checks. */
internal class ChatToken(jwt: String) {
    private val claims: JSONObject? = try {
        jwt.split(".").getOrNull(1)?.let { JSONObject(String(Base64.decode(it, Base64.URL_SAFE), Charsets.UTF_8)) }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: JSONException) {
        null
    }

    val subject: String? = claims?.opt("sub")?.toString()

    /** Also in the last minute: the chat has to be opened with it yet. */
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        val expiry = claims?.optLong("exp", 0) ?: 0
        return expiry > 0 && expiry < nowMs / 1000 + 60
    }
}
