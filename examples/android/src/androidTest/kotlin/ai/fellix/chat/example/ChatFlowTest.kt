package ai.fellix.chat.example

import android.content.Intent
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The SDK against a real panel: `-Pfellix.key=… -Pfellix.host=http://localhost:3103`, with `adb reverse tcp:3103 tcp:3103`. */
@RunWith(AndroidJUnit4::class)
class ChatFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val box: BySelector = By.clazz("android.widget.EditText")
    private val close: BySelector = By.text("Close chat")

    @Before
    fun open() {
        assumeTrue("fellix.key names no channel", BuildConfig.FELLIX_KEY.isNotEmpty())
        val context = instrumentation.targetContext
        context.startActivity(
            Intent(context, ExampleActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        find(By.text("Chat"))
    }

    private fun find(selector: BySelector, seconds: Long = 10): UiObject2 {
        val found = device.wait(Until.findObject(selector), seconds * 1000)
        if (found == null) keep("missing")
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
        find(By.text("Write a message")).click()
        assertEquals(text, find(box, 40).text)
        keep("composer")

        find(box).click()
        device.wait(Until.hasObject(By.pkg("com.google.android.inputmethod.latin")), 5000)
        Thread.sleep(1000)
        keep("keyboard")
        val keyboard = instrumentation.uiAutomation.windows.firstOrNull { it.type == 2 }?.let { window -> Rect().also(window::getBoundsInScreen) }
        if (keyboard != null) assertTrue("the keyboard covers the message box", find(box).visibleBounds.bottom <= keyboard.top)
        find(By.text("Send")).click()
        find(By.text(text).clazz("android.widget.TextView"), 15)
        keep("sent")

        // The first press may only put the keyboard away.
        device.pressBack()
        if (device.wait(Until.findObject(By.text("Write a message")), 2000) == null) device.pressBack()
        find(By.text("Write a message"))
    }

    @Test
    fun theHelpCentreOpensAndItsCloseButtonLeaves() {
        find(By.text("Help centre")).click()
        find(close, 40)
        keep("help")
        find(close).click()
        find(By.text("Help centre"))
    }

    @Test
    fun theLauncherOpensTheChat() {
        find(By.text("Launcher")).click()
        val launcher = find(By.desc("Chat with us"))
        keep("launcher")
        launcher.click()
        find(close, 40)
        device.pressBack()
        find(By.text("Launcher")).click()
        assertTrue(device.wait(Until.gone(By.desc("Chat with us")), 3000))
    }
}
