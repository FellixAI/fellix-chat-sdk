package ai.fellix.chat.example

import ai.fellix.chat.FellixChat
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

/** The SDK against a real panel: `-Pfellix.key=… -Pfellix.host=http://localhost:3103`, with `adb reverse tcp:3103 tcp:3103`. */
@RunWith(AndroidJUnit4::class)
class ChatFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val box: BySelector = By.clazz("android.widget.EditText")
    /** `-e fellix.app ai.fellix.chat.rnexample` drives the React Native example instead. */
    private val other: String? = InstrumentationRegistry.getArguments().getString("fellix.app")

    @get:Rule
    val test = TestName()

    /** `-Pfellix.only=<test>` builds one test in, for a device farm that runs all of them. */
    @Before
    fun open() {
        val only = BuildConfig.FELLIX_ONLY_TEST
        assertTrue("fellix.only names no test: $only", only.isEmpty() || javaClass.methods.any { it.name == only })
        assumeTrue("not the test asked for", only.isEmpty() || only == test.methodName)
        need("fellix.key names no channel", BuildConfig.FELLIX_KEY.isNotEmpty())
        start()
    }

    /** What a test cannot run without: it is skipped, or fails when it was asked for by name. */
    private fun need(message: String, met: Boolean) =
        if (BuildConfig.FELLIX_ONLY_TEST.isEmpty()) assumeTrue(message, met) else assertTrue(message, met)

    private fun start(extras: String = "") {
        val screen = other?.let { "$it/.MainActivity" } ?: "${instrumentation.targetContext.packageName}/.ExampleActivity"
        device.executeShellCommand("am start -W -f 0x10008000 -n $screen $extras")
        find(button("Chat"), 40)
    }

    /** React Native writes a button in capitals. */
    private fun button(title: String): BySelector = By.text(Pattern.compile(Pattern.quote(title), Pattern.CASE_INSENSITIVE))

    /** A message; its time stands in the same text. */
    private fun bubble(text: String): BySelector = By.clazz("android.widget.TextView").textStartsWith(text)

    /** The page's own close button. */
    private fun close(seconds: Long = 10, name: String = "Close chat") = page(name, seconds)

    /** A button of the page. A web view gives its name as text, and a newer one as a description. */
    private fun page(name: String, seconds: Long = 10): UiObject2 {
        val named = device.wait({ it.findObject(By.desc(name)) ?: it.findObject(By.text(name)) }, seconds * 1000)
        if (named == null) keep("missing-${test.methodName}")
        assertNotNull("the button \"$name\" is not on screen", named)
        return named
    }

    private fun find(selector: BySelector, seconds: Long = 10): UiObject2 {
        val found = device.wait(Until.findObject(selector), seconds * 1000)
        if (found == null) {
            keep("missing-${test.methodName}")
        }
        assertNotNull("$selector is not on screen", found)
        return found
    }

    private fun keep(name: String) {
        device.waitForIdle()
        device.takeScreenshot(File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png"))
    }

    @Test
    fun aWrittenMessageWaitsInTheBoxAndThePersonSendsIt() {
        val text = "My card does not scan"
        find(button("Write a message")).click()
        find(box, 40)
        find(By.clazz("android.widget.EditText").text(text), 5)
        keep("composer")

        find(box).click()
        device.wait(Until.hasObject(By.pkg("com.google.android.inputmethod.latin")), 5000)
        Thread.sleep(1000)
        keep("keyboard")
        val keyboard = instrumentation.uiAutomation.windows.firstOrNull { it.type == 2 }?.let { window -> Rect().also(window::getBoundsInScreen) }
        if (keyboard != null) assertTrue("the keyboard covers the message box", find(box).visibleBounds.bottom <= keyboard.top)
        val before = device.findObjects(bubble(text)).size
        page("Send").click()
        val sent = device.wait({ it.findObjects(bubble(text)).size > before }, 40_000)
        keep("sent")
        assertTrue("the message is not in the conversation", sent)

        // The first press may only put the keyboard away.
        device.pressBack()
        if (device.wait(Until.findObject(button("Write a message")), 2000) == null) device.pressBack()
        find(button("Write a message"))
    }

    @Test
    fun theHelpCentreOpensAndItsCloseButtonLeaves() {
        find(button("Help centre")).click()
        close(40)
        keep("help")
        close().click()
        find(button("Help centre"))
    }

    @Test
    fun theLauncherOpensTheChat() {
        find(button("Launcher")).click()
        val launcher = find(By.desc("Chat with us"))
        keep("launcher")
        launcher.click()
        close(40)
        device.pressBack()
        find(button("Launcher")).click()
        assertTrue(device.wait(Until.gone(By.desc("Chat with us")), 3000))
    }

    /** Needs `-Pfellix.jwt`, signed for this channel. */
    @Test
    fun aPersonsConversationLeavesWithThem() {
        need("fellix.jwt names nobody", BuildConfig.FELLIX_JWT.isNotEmpty())
        val text = "Signed in ${System.currentTimeMillis() / 1000}"
        find(button("Sign in")).click()
        find(button("Chat")).click()
        find(box, 40).text = text
        page("Send").click()
        find(bubble(text), 40)
        close().click()

        find(button("Sign out")).click()
        find(button("Chat")).click()
        find(box, 40)
        Thread.sleep(3000)
        assertNull(device.findObject(bubble(text)))
        keep("signed-out")
        close().click()

        find(button("Sign in")).click()
        find(button("Chat")).click()
        find(bubble(text), 40)
        keep("signed-in-again")
    }

    /**
     * Needs `-Pfellix.jwt` of a person with two conversations. `-Pfellix.conversation` is the older one, and
     * `-Pfellix.conversation.text` its last reply.
     */
    @Test
    fun aPressedPushOpensItsConversation() {
        val conversation = BuildConfig.FELLIX_CONVERSATION
        need("fellix.conversation names no conversation", conversation.isNotEmpty() && BuildConfig.FELLIX_JWT.isNotEmpty())
        val said = bubble(BuildConfig.FELLIX_CONVERSATION_TEXT)
        find(button("Allow pushes")).click()
        device.wait(Until.findObject(button("Allow")), 3000)?.click()
        find(button("Sign in")).click()

        find(button("Take a push")).click()
        device.pressHome()
        device.openNotification()
        find(By.text("A reply waits for you")).click()
        find(said, 40)
        keep("push-open")
        close().click()

        if (other != null) {
            find(button("Take a push")).click()
            device.openNotification()
            find(By.text("A reply waits for you")).click()
            find(said, 40)
            keep("push-front")
            close().click()

            // The app is gone when the person presses.
            find(button("Take a push")).click()
            device.pressHome()
            Thread.sleep(2000)
            device.executeShellCommand("am kill $other")
            assertEquals("the app still runs", "", device.executeShellCommand("pidof $other").trim())
            device.openNotification()
            find(By.text("A reply waits for you")).click()
            find(said, 40)
            keep("push-cold")
            close().click()
            return
        }

        // Firebase starts the app this way when a push it showed itself is pressed. The test shares the
        // app's process, so the page is loaded already; a cold start is driven by hand.
        device.executeShellCommand(
            "am start -W -f 0x10008000 -n ${instrumentation.targetContext.packageName}/.ExampleActivity --es fellix chat --es conversation_id $conversation")
        find(said, 40)
        keep("push-started")
        close().click()
        find(button("Sign out")).click()
        Thread.sleep(5000)
    }

    /**
     * Needs `-Pfellix.firebase` and, in Fellix, its service account. `-e fellix.replies` names two replies, split by a
     * bar, that the server sends to the older conversation: one when the phone is registered, one when the first was read.
     */
    @Test
    fun aPushFromFirebaseOpensItsConversation() {
        val replies = InstrumentationRegistry.getArguments().getString("fellix.replies").orEmpty().split("|")
        assumeTrue("fellix.replies names no two replies", replies.size == 2)
        find(button("Allow pushes")).click()
        device.wait(Until.findObject(button("Allow")), 3000)?.click()
        find(button("Sign in")).click()

        for ((reply, behind) in replies.zip(listOf(false, true))) {
            if (behind) device.pressHome()
            device.openNotification()
            find(By.text(reply), 60)
            keep(if (behind) "firebase-shade-behind" else "firebase-shade-open")
            find(By.text(reply)).click()
            // The drawer shows the same words until it has closed.
            find(bubble(reply).pkg(instrumentation.targetContext.packageName), 40)
            // The page needs a moment to tell Fellix that the reply was read.
            Thread.sleep(3000)
            keep(if (behind) "firebase-behind" else "firebase-open")
            close().click()
            find(button("Sign out"))
        }
        find(button("Sign out")).click()
        Thread.sleep(5000)
    }

    @Test
    fun anAppWithANewerTokenIsAskedForIt() {
        need("fellix.jwt names nobody", BuildConfig.FELLIX_JWT.isNotEmpty())
        find(button("Sign in with a refused token")).click()
        find(button("Chat")).click()
        find(box, 40)
        keep("renewed")
    }

    /**
     * Needs `-Pfellix.button`, the key of a chat button of this channel, and `-Pfellix.button.message`, its message. With
     * `-Pfellix.button.question` it also waits for the button's question. They are built in, as a device farm takes no arguments.
     */
    @Test
    fun aChatButtonSendsItsMessageAndAnUnknownKeySendsNothing() {
        val key = BuildConfig.FELLIX_BUTTON
        need("fellix.button names no chat button", key.isNotEmpty() && BuildConfig.FELLIX_BUTTON_MESSAGE.isNotEmpty() && other == null)
        val said = bubble(BuildConfig.FELLIX_BUTTON_MESSAGE)
        fun press() {
            find(button("Press a chat button")).click()
            find(box, 40)
            Thread.sleep(3000)
        }
        fun leave() {
            close().click()
            find(button("Press a chat button"))
        }

        // A sign-out makes a new visitor: the last run's conversation would count here.
        start("--es fellix.button no-such-button")
        find(button("Sign out"), 40).click()
        press()
        keep("unknown-key")
        assertEquals("an unknown key sent a message", 0, device.findObjects(said).size)
        assertNull("the key itself was sent", device.findObject(bubble("no-such-button")))
        leave()

        start("--es fellix.button $key")
        press()
        find(said, 40)
        keep("button-sent")
        assertEquals(1, device.findObjects(said).size)
        if (BuildConfig.FELLIX_BUTTON_QUESTION.isNotEmpty()) {
            find(bubble(BuildConfig.FELLIX_BUTTON_QUESTION), 40)
            keep("button-asked")
            leave()
            press()
            keep("button-again")
            assertEquals("a second press sent the message again while its question waits", 1, device.findObjects(said).size)
        }
        leave()
    }

    /** The press waits for a page that is not loaded. Run it alone: another test in the same process leaves a loaded page. */
    @Test
    fun aChatButtonPressedBeforeThePageIsLoadedSendsItsMessage() {
        need("fellix.button names no chat button", BuildConfig.FELLIX_BUTTON.isNotEmpty() && BuildConfig.FELLIX_BUTTON_MESSAGE.isNotEmpty() && other == null)
        val said = bubble(BuildConfig.FELLIX_BUTTON_MESSAGE)
        find(button("Sign out")).click()
        find(button("Press a chat button")).click()
        assertNull("the page was loaded already", device.findObject(box))
        find(said, 40)
        Thread.sleep(3000)
        keep("button-cold")
        assertEquals(1, device.findObjects(said).size)
        close().click()
        find(button("Press a chat button"))
    }

    /** Presses a button of the screen with its own look, and waits until that screen says it has the look and language. */
    private fun choose(title: String, now: String) {
        find(button(title)).click()
        find(By.text(now))
    }

    private fun phoneNight() = device.executeShellCommand("cmd uimode night").substringAfter(":").trim()

    private fun openOwnLook() {
        need("for the native example", other == null)
        device.executeShellCommand("am start -W -f 0x10008000 -n ${instrumentation.targetContext.packageName}/.OwnLookActivity")
        // Another test of this process may have left its choice.
        find(button("Phone language")).click()
        find(By.text(Pattern.compile(".*, en")))
        choose("Phone look", "light, en")
    }

    private fun assertChatIs(dark: Boolean, name: String) {
        find(button("Chat")).click()
        // The SDK's own close button stands there until the page is ready. The message box is the page's.
        find(box, 40)
        // The page fades from one look to the other.
        val right = device.wait({ (brightness() < 128) == dark }, 5000)
        keep(name)
        assertTrue("$name: the chat is ${if (dark) "light" else "dark"}", right)
        close().click()
        find(button("Phone look"))
    }

    /** The middle of the screen, from 0 to 255. */
    private fun brightness(): Int {
        val shot = instrumentation.uiAutomation.takeScreenshot()
        val points = (1..9).flatMap { x -> (3..7).map { y -> shot.getPixel(shot.width * x / 10, shot.height * y / 10) } }
        return points.sumOf(::brightness) / points.size
    }

    private fun brightness(x: Int, y: Int) = brightness(instrumentation.uiAutomation.takeScreenshot().getPixel(x, y))

    private fun brightness(colour: Int) = (Color.red(colour) + Color.green(colour) + Color.blue(colour)) / 3

    @Test
    fun theChatTakesTheLookTheAppSet() {
        val night = phoneNight()
        try {
            device.executeShellCommand("cmd uimode night no")
            openOwnLook()
            assertChatIs(dark = false, "look-phone-light")
            choose("Dark", "dark, en")
            assertChatIs(dark = true, "look-dark-on-light")

            device.executeShellCommand("cmd uimode night yes")
            choose("Light", "light, en")
            assertChatIs(dark = false, "look-light-on-dark")
            choose("Phone look", "dark, en")
            assertChatIs(dark = true, "look-phone-dark")

            device.executeShellCommand("cmd uimode night no")
            find(By.text("light, en"))
            assertChatIs(dark = false, "look-phone-light-again")
        } finally {
            device.executeShellCommand("cmd uimode night $night")
        }
    }

    @Test
    fun theLauncherTakesTheLookOfTheScreenBelowIt() {
        fun assertLauncherIs(light: Boolean, name: String) {
            val right = device.wait({
                val bounds = it.findObject(By.desc("Chat with us"))?.visibleBounds
                // Inside the round button and beside its picture.
                bounds != null && (brightness(bounds.left + bounds.width() / 8, bounds.centerY()) > 128) == light
            }, 5000)
            keep(name)
            assertTrue("$name: the button is ${if (light) "dark" else "light"}", right)
        }
        val night = phoneNight()
        try {
            device.executeShellCommand("cmd uimode night no")
            start()
            find(button("Launcher")).click()
            assertLauncherIs(light = false, "launcher-phone-light")
            device.executeShellCommand("cmd uimode night yes")
            assertLauncherIs(light = true, "launcher-phone-dark")
            device.executeShellCommand("cmd uimode night no")
            assertLauncherIs(light = false, "launcher-phone-light-again")
            if (other != null) {
                find(button("Dark look")).click()
                assertLauncherIs(light = true, "launcher-app-dark")
                find(button("Dark look")).click()
                assertLauncherIs(light = false, "launcher-app-light")
            }
        } finally {
            device.executeShellCommand("cmd uimode night $night")
            if (other == null) instrumentation.runOnMainSync { FellixChat.setLauncherVisible(false) } else device.executeShellCommand("am force-stop $other")
        }
    }

    @Test
    fun theChatTakesTheLanguageTheAppSet() {
        fun assertChatSays(launcher: String, close: String, name: String) {
            find(By.desc(launcher)).click()
            find(box, 40)
            close(name = close)
            keep(name)
            close(name = close).click()
            find(button("Phone language"))
        }
        val app = instrumentation.targetContext.packageName
        val night = phoneNight()
        try {
            device.executeShellCommand("cmd uimode night no")
            openOwnLook()
            find(button("Launcher")).click()
            assertChatSays("Chat with us", "Close chat", "language-phone")
            choose("Turkish", "light, tr")
            assertChatSays("Bize yazın", "Sohbeti kapat", "language-app")
            choose("Phone language", "light, en")
            assertChatSays("Chat with us", "Close chat", "language-phone-again")
            // Before Android 13, AppCompat gives a language to the app's screens only.
            choose("Turkish on this screen", "light, tr")
            assertChatSays("Bize yazın", "Sohbeti kapat", "language-screen")
            choose("Phone language", "light, en")

            // From Android 13 on, the person can change the app's language in the phone's settings and come back to the open chat.
            if (Build.VERSION.SDK_INT < 33) return
            find(By.desc("Chat with us")).click()
            find(box, 40)
            close()
            device.executeShellCommand("cmd locale set-app-locales $app --locales tr")
            close(name = "Sohbeti kapat")
            keep("language-open")
            close(name = "Sohbeti kapat").click()
            find(By.desc("Bize yazın"))
        } finally {
            device.executeShellCommand("cmd locale set-app-locales $app --locales")
            instrumentation.runOnMainSync { FellixChat.setLauncherVisible(false) }
            device.executeShellCommand("cmd uimode night $night")
        }
    }

    @Test
    fun theReactNativeCallsAnswer() {
        need("for the React Native example", other != null)
        find(By.text("Ready"), 30)
        find(button("Wrong id")).click()
        find(By.text("Wrong id: invalid_argument"))
        find(button("Send attributes")).click()
        find(By.text("Send attributes: done"))
        find(button("Intercom compose")).click()
        find(box, 40)
        find(By.clazz("android.widget.EditText").text("From the old name"), 5)
        keep("intercom")
    }
}
