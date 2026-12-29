package ai.fellix.chat.example

import ai.fellix.chat.FellixChat
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/** A screen of an app that lets the person choose a look and a language apart from the phone's. */
class OwnLookActivity : AppCompatActivity() {
    override fun attachBaseContext(base: Context) {
        val own = screenLocale ?: return super.attachBaseContext(base)
        super.attachBaseContext(base.createConfigurationContext(Configuration().apply { setLocale(own) }))
    }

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
                setOnClickListener { action() }
            })
        button("Dark") { AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES) }
        button("Light") { AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO) }
        button("Phone look") { AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) }
        button("Turkish") { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("tr")) }
        button("Turkish on this screen") { choose(Locale.forLanguageTag("tr")) }
        button("Phone language") {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            choose(null)
        }
        button("Launcher") { FellixChat.setLauncherVisible(true) }
        button("Chat") { FellixChat.present(this) }
        val now = resources.configuration
        val dark = now.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        list.addView(TextView(this).apply { text = "${if (dark) "dark" else "light"}, ${now.locales[0].language}" })
        setContentView(list)
    }

    private fun choose(locale: Locale?) {
        if (screenLocale == locale) return
        screenLocale = locale
        recreate()
    }

    private companion object {
        var screenLocale: Locale? = null
    }
}
