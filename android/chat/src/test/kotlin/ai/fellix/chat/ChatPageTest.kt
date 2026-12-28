package ai.fellix.chat

import android.net.Uri
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
}
