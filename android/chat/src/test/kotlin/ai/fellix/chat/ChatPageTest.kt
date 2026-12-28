package ai.fellix.chat

import android.net.Uri
import android.os.Looper
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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

    private fun token(claims: String) =
        "h." + Base64.encodeToString(claims.toByteArray(), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP) + ".s"

    @Test
    fun aTokenSaysWhoAndUntilWhen() {
        assertEquals("Ayşe ğ?>", ChatToken(token("""{"sub":"Ayşe ğ?>","exp":2000}""")).subject)
        assertEquals("42", ChatToken(token("""{"sub":42}""")).subject)
        assertFalse(ChatToken(token("""{"exp":2000}""")).isExpired(1_000_000))
        assertTrue(ChatToken(token("""{"exp":1050}""")).isExpired(1_000_000))
        assertFalse(ChatToken(token("""{"sub":"a"}""")).isExpired(1_000_000))
        for (bad in listOf("", "a", "a.b.c", "a.%%.c")) {
            assertNull(bad, ChatToken(bad).subject)
            assertFalse(bad, ChatToken(bad).isExpired())
        }
    }

    @Test
    fun aTokenThatRanOutIsAskedForAgainAndASignOutWinsOverTheAnswer() {
        val session = ChatSession(ApplicationProvider.getApplicationContext(), "wc_pk_1", FellixOptions(preloads = false)) {}
        val answers = mutableListOf<FellixUserJwtCallback>()
        session.jwtProvider = FellixUserJwtProvider { answers += it }
        session.login(token("""{"sub":"ada","exp":1}"""))
        session.receive(ChatEvent.Loaded)
        assertEquals(1, answers.size)

        val fresh = token("""{"sub":"ada","exp":4000000000}""")
        answers.single().onUserJwt(fresh)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(fresh, session.jwt)
        session.receive(ChatEvent.Loaded)
        assertEquals("a token that still holds is not asked for", 1, answers.size)

        session.login(token("""{"sub":"ada","exp":2}"""))
        session.receive(ChatEvent.Loaded)
        session.logout()
        answers.last().onUserJwt(fresh)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(session.jwt)
    }
}
