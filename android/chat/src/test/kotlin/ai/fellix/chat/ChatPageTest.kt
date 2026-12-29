package ai.fellix.chat

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Looper
import android.util.Base64
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatPageTest {
    @Test
    fun theAddressNamesTheKeyAndTheAppButNeverThePerson() {
        assertEquals(
            "https://widget.fellix.ai/app?k=wc_pk_1&platform=android&sdk=${BuildConfig.SDK_VERSION}&app=com.acme.app",
            ChatPage.url("https://widget.fellix.ai", "wc_pk_1", "com.acme.app"),
        )
    }

    @Test
    fun bootCarriesWhatTheAppSaidBeforeThePageLoaded() {
        val boot = ChatCommand.boot(
            "signed",
            mapOf("plan" to "pro", "seats" to 3, "trial" to true, "bad" to Double.NaN, "list" to listOf(1), "none" to null),
            "tr",
            "dark",
            true,
            FellixDestination.Conversation(42),
            ChatInsets(top = 24, bottom = 34),
            true,
        )
        assertEquals("signed", boot.getString("jwt"))
        assertEquals("""{"plan":"pro","seats":3,"trial":true}""", boot.getJSONObject("attributes").toString())
        assertEquals(42, boot.getJSONObject("target").getInt("conversation_id"))
        assertEquals("""{"top":24,"right":0,"bottom":34,"left":0}""", boot.getJSONObject("insets").toString())
        assertTrue(boot.getBoolean("reset"))
    }

    @Test
    fun aChatButtonTravelsWithItsKeyAndTheAppsOwnWords() {
        assertEquals("""{"button":"branded-app"}""", ChatCommand.target(FellixDestination.Button("branded-app")).toString())
        assertEquals("Hi", ChatCommand.target(FellixDestination.Button("branded-app", "Hi")).getString("text"))
    }

    @Test
    fun textCannotEndTheScriptItTravelsIn() {
        val text = "\"); alert(1); //\n</script>\u2028\u2029'"
        val script = ChatPage.script(ChatCommand.go(FellixDestination.Composer(text)))
        assertFalse(script.contains('\u2028'))
        assertFalse(script.contains('\n'))
        val body = JSONObject(script.substringAfter("receive(").removeSuffix(")"))
        assertEquals(text, body.getJSONObject("target").getString("text"))
    }

    @Test
    fun eventsAreReadAndUnknownOnesPassedOver() {
        assertEquals(ChatEvent.Loaded, ChatEvent.read("""{"type":"loaded","bridge":1}"""))
        assertEquals(ChatEvent.Unread(3), ChatEvent.read("""{"type":"unread","count":3}"""))
        assertEquals(ChatEvent.Unread(0), ChatEvent.read("""{"type":"unread","count":-3}"""))
        assertEquals(
            ChatEvent.File("x.ics", "text/calendar", "A"),
            ChatEvent.read("""{"type":"file","name":"../../x.ics","mime":"text/calendar","text":"A"}"""),
        )
        assertNull(ChatEvent.read("""{"type":"file","name":"..","mime":"","text":"A"}"""))
        assertNull(ChatEvent.read("""{"type":"later"}"""))
        assertNull(ChatEvent.read("nonsense"))
        assertNull(ChatEvent.read(null))
    }

    @Test
    fun onlyOurOwnOriginCountsAsThePage() {
        val ours = ChatPage.origin(Uri.parse("https://widget.fellix.ai"))
        assertEquals(ours, ChatPage.origin(Uri.parse("https://widget.fellix.ai:443/?k=1")))
        for (other in listOf("http://widget.fellix.ai/", "https://widget.fellix.ai.evil.example/", "https://widget.fellix.ai:8443/")) {
            assertFalse(other, ours == ChatPage.origin(Uri.parse(other)))
        }
    }

    @Test
    fun codeAndLocalFilesOpenNowhere() {
        for (link in listOf("https://acme.com", "mailto:a@acme.com", "tel:+15550100", "acme://order/1")) {
            assertTrue(link, ChatPage.opensOutside(Uri.parse(link)))
        }
        for (link in listOf("javascript:alert(1)", "file:///etc/hosts", "data:text/html,x", "about:blank", "intent://x#Intent;end", "content://x")) {
            assertFalse(link, ChatPage.opensOutside(Uri.parse(link)))
        }
    }

    @Test
    fun aKeyThatIsNoKeyIsRefused() {
        assertTrue(ChatPage.isKey("wc_pk_AZaz09-_"))
        for (key in listOf("", "a b", "k&x=1", "ключ")) assertFalse(key, ChatPage.isKey(key))
    }

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val notifications get() = context.getSystemService(NotificationManager::class.java)

    @Test
    fun thePageHearsThePushTokenAtItsStartAndWhenItChanges() {
        val session = ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}
        val told = mutableListOf<JSONObject>()
        session.onCommand = { told.add(it) }
        session.setPushToken("one")
        assertTrue(told.isEmpty())
        session.receive(ChatEvent.Loaded)
        assertEquals("one", told.single().getJSONObject("push").getString("token"))
        session.setPushToken("one")
        session.setPushToken("two")
        assertEquals(listOf("two"), told.drop(1).map { it.getJSONObject("push").getString("token") })
        assertEquals("Messages", notifications.getNotificationChannel(ChatPush.CHANNEL).name)
    }

    @Test
    fun aLoadedPageHearsALookOrLanguageThatChangedWhileTheChatWasClosed() {
        val session = ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}
        val said = mutableListOf<String>()
        session.onCommand = { if (it.getString("type") == "context") said += "${it.getString("language")} ${it.getString("scheme")}" }
        val app = Robolectric.buildActivity(Activity::class.java).setup()
        session.receive(ChatEvent.Loaded)

        // From Android 13 on, an app's own language changes for its screens and for the app itself at once.
        for (now in listOf("tr", "tr-night", "en-rUS-notnight")) {
            app.pause()
            RuntimeEnvironment.setQualifiers("+$now")
            app.configurationChange(context.resources.configuration)
            app.resume()
        }
        app.pause().resume()
        assertEquals(listOf("tr light", "tr dark", "en-US light"), said)
        session.launcher.remove()
    }

    /** React Native's screen is one of these: it stays the same object when the look changes. */
    @Test
    fun theLauncherChangesItsColoursOnAScreenThatHandlesTheLookItself() {
        val name = ComponentName(context, Activity::class.java)
        shadowOf(context.packageManager).addOrUpdateActivity(ActivityInfo().apply {
            packageName = name.packageName
            this.name = name.className
            configChanges = ActivityInfo.CONFIG_UI_MODE
        })
        val launcher = ChatLauncher(ApplicationProvider.getApplicationContext(), { "Chat with us" }, {}, {})
        val screen = Robolectric.buildActivity(Activity::class.java).setup()
        launcher.setVisible(true)
        val found = ArrayList<View>()
        screen.get().window.decorView.findViewsWithText(found, "Chat with us", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        val button = found.single()
        fun ground() = (button.background as GradientDrawable).color!!.defaultColor

        assertEquals(Color.rgb(23, 23, 23), ground())
        for ((look, expected) in listOf("night" to Color.WHITE, "notnight" to Color.rgb(23, 23, 23))) {
            RuntimeEnvironment.setQualifiers("+$look")
            screen.configurationChange(context.resources.configuration)
            button.viewTreeObserver.dispatchOnPreDraw()
            assertTrue("the screen was made again", button.isAttachedToWindow)
            assertEquals(look, expected, ground())
        }
        launcher.remove()
    }

    @Test
    fun aConversationOpenedBeforeTheSignInIsOpenedAgainAfterIt() {
        val session = ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}
        val told = mutableListOf<JSONObject>()
        session.onCommand = { told.add(it) }
        session.receive(ChatEvent.Loaded)
        session.go(FellixDestination.Conversation(42))
        told.clear()
        session.login(token("""{"sub":"ada"}"""))
        assertEquals(listOf("identify", "go"), told.map { it.getString("type") })
        assertEquals(42, told.last().getJSONObject("target").getInt("conversation_id"))
        told.clear()
        session.login(token("""{"sub":"ada","exp":2}"""))
        assertEquals(listOf("identify"), told.map { it.getString("type") })
    }

    @Test
    fun aPressedPushOpensItsConversationOnce() {
        val pressed = Intent().putExtra("fellix", "chat").putExtra("conversation_id", "42")
        assertEquals(FellixDestination.Conversation(42), ChatPush.take(pressed))
        assertNull(ChatPush.take(pressed))
        assertNull(ChatPush.take(null))
        assertNull(ChatPush.take(Intent().putExtra("conversation_id", "42")))
        assertNull(ChatPush.take(Intent().putExtra("fellix", "chat").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        assertEquals(FellixDestination.Chat, ChatPush.take(Intent().putExtra("fellix", "chat").putExtra("conversation_id", "x")))
    }

    @Test
    fun anAppThatCannotHandOverItsIntentsFindsThePressWaiting() {
        val app = shadowOf(context as android.app.Application)
        app.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val launcher = ComponentName(context, "ai.fellix.chat.test.Launcher")
        shadowOf(context.packageManager).run {
            addActivityIfNotPresent(launcher)
            addIntentFilterForActivity(launcher, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        ChatPush.makeChannel(context, "Messages")
        ChatPush.holdsPresses = true
        try {
            ChatPush.show(context, mapOf("fellix" to "chat", "conversation_id" to "42"), "Acme", "A reply")
            notifications.activeNotifications.single().notification.contentIntent.send()
            val press = app.nextStartedActivity
            assertEquals(PressActivity::class.java.name, press.component?.className)
            assertTrue(Robolectric.buildActivity(PressActivity::class.java, press).create().get().isFinishing)
            assertEquals(launcher, app.nextStartedActivity.component)
            assertEquals("42", ChatPush.pressed?.getStringExtra("conversation_id"))
            ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}.logout()
            assertNull("the next person gets no press of the last one", ChatPush.pressed)
            ChatPush.pressed = press
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(11))
            assertNull("an old press opens nothing", ChatPush.pressed)
        } finally {
            ChatPush.holdsPresses = false
            ChatPush.pressed = null
        }
    }

    @Test
    fun aReplyClearsOnlyTheChatsNotifications() {
        ChatPush.makeChannel(context, "Messages")
        val other = androidx.core.app.NotificationCompat.Builder(context, ChatPush.CHANNEL).setSmallIcon(1).build()
        notifications.notify("fellix-42", 0, other)
        notifications.notify("orders", 7, other)
        ChatPush.clear(context)
        assertEquals(listOf("orders"), notifications.activeNotifications.map { it.tag })
    }

    @Test
    fun aSignOutIsOwedUntilThePageSaysTheServerKnowsAndTakesTheNotificationsAlong() {
        val kept = context.getSharedPreferences("ai.fellix.chat", Context.MODE_PRIVATE)
        val session = ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}
        session.setPushToken("one")
        session.receive(ChatEvent.Loaded)
        ChatPush.show(context, mapOf("fellix" to "chat", "conversation_id" to "42"), "Acme", "Hello")
        session.logout()
        assertEquals(0, notifications.activeNotifications.size)
        assertFalse(kept.getBoolean("reset.wc_pk_1", false))
        val owed = kept.getString("signout.wc_pk_1", null)!!
        session.receive(ChatEvent.read("""{"type":"signed_out","id":"an older one"}""")!!)
        assertEquals(owed, kept.getString("signout.wc_pk_1", null))

        val told = mutableListOf<JSONObject>()
        val next = ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}
        next.onCommand = { told.add(it) }
        next.receive(ChatEvent.Loaded)
        assertEquals(owed, told.single().getString("sign_out"))
        next.receive(ChatEvent.SignedOut(owed))
        assertNull(kept.getString("signout.wc_pk_1", null))
    }

    private fun token(claims: String) =
        "h." + Base64.encodeToString(claims.toByteArray(), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP) + ".s"

    @Test
    fun aTokenSaysWho() {
        assertEquals("Ayşe ğ?>", ChatToken(token("""{"sub":"Ayşe ğ?>","exp":2000}""")).subject)
        assertEquals("42", ChatToken(token("""{"sub":42}""")).subject)
        for (bad in listOf("", "a", "a.b.c", "a.%%.c")) assertNull(bad, ChatToken(bad).subject)
    }

    private val sent = mutableListOf<JSONObject>()

    private fun signedIn(jwt: String, provider: FellixUserJwtProvider?): ChatSession {
        val session = ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}
        session.onCommand = { sent += it }
        session.jwtProvider = provider
        session.login(jwt)
        session.receive(ChatEvent.Loaded)
        sent.clear()
        return session
    }

    private fun said() = sent.map { it.getString("type") to it.optString("jwt") }

    @Test
    fun aRefusedTokenIsAnsweredAlsoWhenThereIsNoOther() {
        val old = token("""{"sub":"ada","exp":1}""")
        val fresh = token("""{"sub":"ada","exp":2}""")
        for ((provider, answer) in listOf(null to old, FellixUserJwtProvider { it.onUserJwt(null) } to old, FellixUserJwtProvider { it.onUserJwt(fresh) } to fresh)) {
            val session = signedIn(old, provider)
            session.receive(ChatEvent.TokenNeeded)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(listOf("identify" to answer), said())
            assertEquals(answer, session.jwt)
        }
    }

    @Test
    fun aChallengeIsAnsweredWithTheProofOrWithNone() {
        assertEquals(ChatEvent.ProofNeeded("one", "123"), ChatEvent.read("""{"type":"proof_needed","challenge":"one","play_project_number":"123"}"""))
        assertEquals(ChatEvent.ProofNeeded("one", null), ChatEvent.read("""{"type":"proof_needed","challenge":"one"}"""))
        assertNull(ChatEvent.read("""{"type":"proof_needed"}"""))
        // The hash the server compares: SHA-256 in base64url, without padding.
        assertEquals("ungWv48Bz-pBQUDeXa4iI7ADYaOWF3qctBD_YfIAFa0", ChatProof.hash("abc"))
        for (proof in listOf("signed", null)) {
            val session = signedIn(token("""{"sub":"ada"}"""), null)
            session.prove = { challenge, project, done -> done(proof.takeIf { challenge == "one" && project == "123" }) }
            session.receive(ChatEvent.ProofNeeded("one", "123"))
            assertEquals(ChatPage.script(ChatCommand.proof("one", proof)), ChatPage.script(sent.single()))
        }
        val session = signedIn(token("""{"sub":"ada"}"""), null)
        session.receive(ChatEvent.ProofNeeded("one", null))
        assertTrue("without a project Google is not asked", sent.single().isNull("proof"))
    }

    @Test
    fun aSignOutWinsOverATokenStillOnItsWay() {
        val answers = mutableListOf<FellixUserJwtCallback>()
        val session = signedIn(token("""{"sub":"ada"}"""), FellixUserJwtProvider { answers += it })
        session.receive(ChatEvent.TokenNeeded)
        session.logout()
        answers.single().onUserJwt(token("""{"sub":"ada","exp":2}"""))
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(session.jwt)
        assertEquals(listOf("logout"), said().map { it.first })
    }
}
