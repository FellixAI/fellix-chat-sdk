package ai.fellix.chat.example

import android.graphics.Rect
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

    /** The page's own close button. A web view gives its name as text, and a newer one as a description. */
    private fun close(seconds: Long = 10): UiObject2 {
        val named = device.wait({ it.findObject(By.desc("Close chat")) ?: it.findObject(By.text("Close chat")) }, seconds * 1000)
        if (named == null) keep("missing")
        assertNotNull("the close button is not on screen", named)
        return named
    }

    private fun find(selector: BySelector, seconds: Long = 10): UiObject2 {
        val found = device.wait(Until.findObject(selector), seconds * 1000)
        if (found == null) {
            keep("missing")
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
        find(By.text("Send")).click()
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
        find(By.text("Send")).click()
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
        need("fellix.conversation names no conversation", conversation.isNotEmpty() && BuildConfig.FELLIX_JWT.isNotEmpty() && other == null)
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
