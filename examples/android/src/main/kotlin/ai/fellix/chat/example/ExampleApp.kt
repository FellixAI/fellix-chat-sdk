package ai.fellix.chat.example

import ai.fellix.chat.FellixChat
import ai.fellix.chat.FellixDestination
import ai.fellix.chat.FellixOptions
import ai.fellix.chat.FellixUnreadListener
import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class ExampleApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val options = if (BuildConfig.FELLIX_HOST.isEmpty()) FellixOptions() else FellixOptions(host = BuildConfig.FELLIX_HOST)
        if (BuildConfig.FELLIX_KEY.isEmpty()) return
        FellixChat.configure(this, BuildConfig.FELLIX_KEY, options)
        FellixChat.setUserJwtProvider { it.onUserJwt(BuildConfig.FELLIX_JWT.ifEmpty { null }) }
    }
}

class ExampleActivity : Activity() {
    private lateinit var unread: TextView
    private lateinit var problem: TextView
    private var launcher = false
    private val listener = FellixUnreadListener { unread.text = "Unread: $it" }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        fun button(title: String, action: () -> Unit) =
            list.addView(Button(this).apply {
                text = title
                isAllCaps = false
                setOnClickListener {
                    try {
                        action()
                    } catch (error: IllegalStateException) {
                        problem.text = error.message
                    }
                }
            })
        button("Chat") { FellixChat.present(this) }
        button("Help centre") { FellixChat.present(this, FellixDestination.Help) }
        button("Book") { FellixChat.present(this, FellixDestination.Booking) }
        button("Write a message") { FellixChat.present(this, FellixDestination.Composer("My card does not scan")) }
        button("Press a chat button") { FellixChat.present(this, FellixDestination.Button(intent.getStringExtra("fellix.button") ?: BuildConfig.FELLIX_BUTTON.ifEmpty { "talk-to-us" })) }
        button("Sign in") { FellixChat.login(BuildConfig.FELLIX_JWT) }
        button("Sign in with a refused token") {
            // The same person, with a signature the server refuses, as it refuses a token that ran out.
            val (named, signature) = BuildConfig.FELLIX_JWT.let { it.substringBeforeLast('.') to it.substringAfterLast('.') }
            FellixChat.login("$named.${signature.reversed()}")
        }
        button("Sign out") { FellixChat.logout() }
        button("Send attributes") { FellixChat.setAttributes(mapOf("plan" to "pro", "seats" to 3)) }
        button("Track order_placed") { FellixChat.track("order_placed") }
        button("Launcher") {
            launcher = !launcher
            FellixChat.setLauncherVisible(launcher)
        }
        unread = TextView(this).apply { text = "Unread: ${FellixChat.unreadCount}" }
        problem = TextView(this)
        list.addView(unread)
        list.addView(problem)
        setContentView(ScrollView(this).apply { addView(list) })
        FellixChat.addUnreadListener(listener)
    }

    override fun onDestroy() {
        FellixChat.removeUnreadListener(listener)
        super.onDestroy()
    }
}
