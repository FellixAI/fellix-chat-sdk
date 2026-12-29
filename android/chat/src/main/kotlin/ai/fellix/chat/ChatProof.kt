package ai.fellix.chat

import android.content.Context
import android.util.Base64
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager.PrepareIntegrityTokenRequest
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenProvider
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenRequest
import java.security.MessageDigest

/** Google Play's word that this is the business's own app, for a chat that opens in verified apps only. */
internal class ChatProof(private val context: Context) {
    private val manager by lazy { IntegrityManagerFactory.createStandard(context) }
    private var kept: Pair<Long, StandardIntegrityTokenProvider>? = null

    /** Gives null where Google gives none: a phone without Google Play, or without a network. */
    fun make(challenge: String, projectNumber: String?, done: (String?) -> Unit) {
        val project = projectNumber?.toLongOrNull() ?: return done(null)
        val provider = kept?.takeIf { it.first == project }?.second ?: return prepare(project, challenge, done)
        ask(provider, challenge) { token ->
            // Google ends a provider that was kept for long.
            if (token != null) done(token) else prepare(project, challenge, done)
        }
    }

    private fun prepare(project: Long, challenge: String, done: (String?) -> Unit) {
        kept = null
        manager.prepareIntegrityToken(PrepareIntegrityTokenRequest.builder().setCloudProjectNumber(project).build())
            .addOnSuccessListener { provider ->
                kept = project to provider
                ask(provider, challenge, done)
            }
            .addOnFailureListener { done(null) }
    }

    private fun ask(provider: StandardIntegrityTokenProvider, challenge: String, done: (String?) -> Unit) {
        provider.request(StandardIntegrityTokenRequest.builder().setRequestHash(hash(challenge)).build())
            .addOnSuccessListener { done(it.token()) }
            .addOnFailureListener { done(null) }
    }

    companion object {
        fun hash(challenge: String): String = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(challenge.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
    }
}
