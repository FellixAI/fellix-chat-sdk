package ai.fellix.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

/** The full screen the chat stands on: the web view, a spinner until it is ready, and a way out at every moment. */
internal class ChatActivity : ComponentActivity() {
    private var session: ChatSession? = null
    private lateinit var root: FrameLayout
    private lateinit var spinner: ProgressBar
    private lateinit var failure: LinearLayout
    private lateinit var message: TextView
    private lateinit var retry: Button
    private lateinit var close: ImageButton
    private var choosing: ValueCallback<Array<Uri>>? = null
    private var photo: Uri? = null
    private var visible = false

    val isShown: Boolean get() = visible

    private val chooser = registerForActivityResult(StartActivityForResult()) { result ->
        val callback = choosing
        val taken = photo
        choosing = null
        photo = null
        val picked = result.data?.let { FileChooserParams.parseResult(result.resultCode, it) ?: clip(it) }
        callback?.onReceiveValue(
            when {
                result.resultCode != RESULT_OK -> null
                !picked.isNullOrEmpty() -> picked
                taken != null -> arrayOf(taken)
                else -> null
            },
        )
    }

    /** The chat's texts follow the language the app chose for it, which can differ from the app's own. */
    override fun attachBaseContext(base: Context) {
        val tag = FellixChat.session?.tag
        if (tag == null) return super.attachBaseContext(base)
        // The language only: a full copy would hold the look and the text size as they are now.
        val configuration = Configuration()
        configuration.fontScale = 0f
        configuration.setLocale(Locale.forLanguageTag(tag))
        super.attachBaseContext(base.createConfigurationContext(configuration))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val session = FellixChat.session
        // The system may bring this screen back in a new process, before the app has named its channel.
        if (session == null) {
            finish()
            return
        }
        this.session = session
        WindowCompat.setDecorFitsSystemWindows(window, false)
        build()
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, given ->
            val bars = given.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = given.getInsets(WindowInsetsCompat.Type.ime()).bottom
            root.setPadding(0, 0, 0, keyboard)
            place(bars.top, bars.right)
            session.setInsets(ChatInsets(css(bars.top), css(bars.right), css(bars.bottom), css(bars.left)))
            WindowInsetsCompat.CONSUMED
        }
        session.screenOpened(this)
        paint()
        show(session.loading)
    }

    /**
     * The web view moves in once the window is there. Put in before that, one that was loaded earlier now and then shows
     * none of its frames, and the chat stays blank until the person touches it.
     */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val session = session ?: return
        root.post { if (!isDestroyed && session.isScreen(this)) attach() }
    }

    override fun onStart() {
        super.onStart()
        visible = true
        session?.screenShown(this, true)
    }

    override fun onStop() {
        visible = false
        session?.screenShown(this, false)
        super.onStop()
    }

    override fun onDestroy() {
        choosing?.onReceiveValue(null)
        choosing = null
        detach()
        session?.screenClosed(this)
        super.onDestroy()
    }

    override fun onConfigurationChanged(configuration: Configuration) {
        super.onConfigurationChanged(configuration)
        paint()
        session?.sendContext()
    }

    fun attach() {
        val web = session?.webView ?: return
        (web.context as? MutableContextWrapper)?.baseContext = this
        (web.parent as? FrameLayout)?.removeView(web)
        root.addView(web, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        show(session?.loading ?: return)
    }

    fun detach() {
        val web = session?.webView ?: return
        if (web.parent === root) root.removeView(web)
    }

    /** The page has its own close button once it is drawn; until then this screen offers one. */
    fun show(loading: ChatSession.Loading) {
        if (!::root.isInitialized) return
        val ready = loading == ChatSession.Loading.READY
        session?.webView?.visibility = if (ready) View.VISIBLE else View.INVISIBLE
        spinner.visibility = if (loading == ChatSession.Loading.LOADING) View.VISIBLE else View.GONE
        failure.visibility = if (loading == ChatSession.Loading.FAILED) View.VISIBLE else View.GONE
        close.visibility = if (ready) View.GONE else View.VISIBLE
    }

    fun paint() {
        val dark = session?.isDark == true
        val ground = if (dark) Color.rgb(23, 23, 23) else Color.WHITE
        val ink = if (dark) Color.WHITE else Color.rgb(23, 23, 23)
        window.setBackgroundDrawable(ColorDrawable(ground))
        root.setBackgroundColor(ground)
        message.setTextColor(ink)
        retry.setTextColor(ink)
        close.setColorFilter(ink)
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    fun chooseFile(callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
        choosing?.onReceiveValue(null)
        choosing = callback
        // `createIntent` asks for the first of the accepted types only.
        val accepted = params.acceptTypes.orEmpty().filter { it.contains('/') }
        val pick = Intent(Intent.ACTION_GET_CONTENT).setType("*/*").apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            if (accepted.isNotEmpty()) putExtra(Intent.EXTRA_MIME_TYPES, accepted.toTypedArray())
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
        }
        val ask = Intent.createChooser(pick, null)
        camera(params)?.let { ask.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(it)) }
        return try {
            chooser.launch(ask)
            true
        } catch (_: ActivityNotFoundException) {
            choosing = null
            photo = null
            false
        }
    }

    /**
     * The camera app takes the picture, so the chat needs no permission. An app that declares CAMERA for its own use and
     * has not been granted it would be refused by the system, and then only the files are offered.
     */
    private fun camera(params: FileChooserParams): Intent? {
        val images = params.acceptTypes.isNullOrEmpty() || params.acceptTypes.any { it.isBlank() || it.startsWith("image/") || it == "*/*" }
        if (!images || declaresCamera() && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return null
        val target = cached("photo-${System.currentTimeMillis()}.jpg") ?: return null
        photo = target
        return Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, target).apply {
            clipData = ClipData.newRawUri(null, target)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun declaresCamera(): Boolean =
        packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions
            ?.contains(Manifest.permission.CAMERA) == true

    fun share(file: ChatEvent.File) {
        val target = cached(file.name, file.text) ?: return
        val send = Intent(Intent.ACTION_VIEW).setDataAndType(target, file.mime.ifEmpty { "text/plain" })
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(send)
        } catch (_: ActivityNotFoundException) {
            val other = Intent(Intent.ACTION_SEND).setType(file.mime.ifEmpty { "text/plain" }).putExtra(Intent.EXTRA_STREAM, target)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(other, null))
        }
    }

    private fun cached(name: String, text: String? = null): Uri? =
        try {
            val folder = File(cacheDir, "fellix-chat").apply { mkdirs() }
            val file = File(folder, name)
            if (text == null) file.createNewFile() else file.writeText(text)
            FileProvider.getUriForFile(this, "$packageName.fellix.chat.files", file)
        } catch (_: IOException) {
            null
        }

    private fun clip(data: Intent): Array<Uri>? = data.clipData?.let { clip -> Array(clip.itemCount) { clip.getItemAt(it).uri } }

    private fun build() {
        root = FrameLayout(this)
        spinner = ProgressBar(this)
        message = TextView(this).apply {
            setText(R.string.fellix_chat_load_failed)
            textSize = 16f
            gravity = Gravity.CENTER
        }
        retry = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            setText(R.string.fellix_chat_retry)
            isAllCaps = false
            minHeight = px(48)
            setOnClickListener {
                session?.load()
                attach()
            }
        }
        failure = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(px(32), 0, px(32), 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            addView(message, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(retry, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(8) })
        }
        close = ImageButton(this, null, android.R.attr.borderlessButtonStyle).apply {
            setImageResource(R.drawable.fellix_chat_close)
            contentDescription = getString(R.string.fellix_chat_close)
            setOnClickListener { finish() }
        }
        root.addView(spinner, FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER))
        root.addView(failure, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
        root.addView(close, FrameLayout.LayoutParams(px(48), px(48), Gravity.TOP or Gravity.END))
        place(0, 0)
    }

    private fun place(top: Int, side: Int) {
        val params = close.layoutParams as FrameLayout.LayoutParams
        params.topMargin = top + px(4)
        params.marginEnd = side + px(4)
        close.layoutParams = params
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).roundToInt()

    private fun css(px: Int) = (px / resources.displayMetrics.density).roundToInt()
}
