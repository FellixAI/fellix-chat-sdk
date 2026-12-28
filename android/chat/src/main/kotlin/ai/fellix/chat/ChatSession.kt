package ai.fellix.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.util.UUID

/** One channel's chat: its web view, what the app has told it, and what it has told the app. */
internal class ChatSession(
    private val application: Application,
    val key: String,
    private val options: FellixOptions,
    private val tellUnread: (Int) -> Unit,
) {
    enum class Loading { IDLE, LOADING, READY, FAILED }

    private class Moment(val id: String, val name: String)

    private val main = Handler(Looper.getMainLooper())
    private val preferences = application.getSharedPreferences("ai.fellix.chat", Context.MODE_PRIVATE)
    private val origin = ChatPage.origin(Uri.parse(options.host))
    private val giveUp = Runnable { fail() }
    private var jwt: String? = null
    private val attributes = LinkedHashMap<String, Any?>()
    private val moments = ArrayDeque<Moment>()
    private var language: String? = options.language
    private var pageBooted = false
    private var pendingDestination: FellixDestination? = null
    private var insets = ChatInsets()
    private var screen: ChatActivity? = null
    private var opening = false

    val launcher = ChatLauncher(application) { present(it, FellixDestination.Chat) }
    var appearance: FellixAppearance = options.appearance
        private set
    var webView: WebView? = null
        private set
    var loading = Loading.IDLE
        private set(value) {
            if (field == value) return
            field = value
            screen?.show(value)
        }
    var unread = 0
        private set(value) {
            if (field == value) return
            field = value
            launcher.setBadge(value)
            tellUnread(value)
        }
    val isPresented: Boolean get() = screen != null

    // What the app says

    fun login(token: String) {
        if (jwt == token) return
        jwt = token
        send(ChatCommand.identify(token))
    }

    fun logout() {
        jwt = null
        attributes.clear()
        moments.clear()
        pendingDestination = null
        unread = 0
        // Kept until a page has heard it: the app may stop before the chat ever loads again, and the last person's
        // conversation must not be there for the next one.
        if (pageBooted) send(ChatCommand.logout()) else owesReset = true
    }

    fun merge(given: Map<String, Any?>) {
        attributes.putAll(given)
        send(ChatCommand.attributes(given))
    }

    fun track(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val moment = Moment(UUID.randomUUID().toString(), trimmed)
        moments.addLast(moment)
        while (moments.size > MOMENTS_KEPT) moments.removeFirst()
        send(ChatCommand.track(moment.id, moment.name))
    }

    fun setLanguage(language: String?) {
        this.language = language
        sendContext()
    }

    fun setAppearance(appearance: FellixAppearance) {
        this.appearance = appearance
        sendContext()
        screen?.paint()
    }

    // The screen

    fun present(context: Context, destination: FellixDestination) {
        land(destination)
        load()
        if (screen != null || opening) return
        opening = true
        val intent = Intent(context, ChatActivity::class.java)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun dismiss() {
        screen?.finish()
    }

    fun screenOpened(activity: ChatActivity) {
        opening = false
        screen = activity
        // Reached after the system restored the activity in a new process, where nothing was loaded yet.
        load()
    }

    fun screenShown(visible: Boolean) = send(ChatCommand.visibility(visible))

    fun screenClosed(activity: ChatActivity) {
        if (screen !== activity) return
        screen = null
        (webView?.context as? MutableContextWrapper)?.baseContext = application
    }

    fun setInsets(next: ChatInsets) {
        if (insets == next) return
        insets = next
        send(ChatCommand.insets(next))
    }

    private fun land(destination: FellixDestination) {
        // `Chat` on a loaded chat keeps the place the person left it in, as a website's bubble does.
        if (destination == FellixDestination.Chat) return
        if (pageBooted) send(ChatCommand.go(destination)) else pendingDestination = destination
    }

    // The page

    fun load() {
        if (loading != Loading.IDLE && loading != Loading.FAILED) return
        pageBooted = false
        loading = Loading.LOADING
        val view = webView ?: makeWebView()
        if (view == null) {
            fail()
            return
        }
        webView = view
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, LOAD_DEADLINE_MS)
        view.loadUrl(ChatPage.url(options.host, key, application.packageName))
    }

    private fun fail() {
        if (loading != Loading.LOADING) return
        main.removeCallbacks(giveUp)
        webView?.stopLoading()
        pageBooted = false
        loading = Loading.FAILED
    }

    /** Stops this session for good: another key takes its place. */
    fun end() {
        dismiss()
        main.removeCallbacks(giveUp)
        launcher.remove()
        dropWebView()
        unread = 0
    }

    private fun dropWebView() {
        val view = webView ?: return
        webView = null
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    /** Null on a phone whose WebView is missing, disabled, or too old to say which page is speaking to the app. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun makeWebView(): WebView? {
        val view = try {
            WebView(MutableContextWrapper(application))
        } catch (_: RuntimeException) {
            return null
        }
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            view.destroy()
            return null
        }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(true)
            setSupportZoom(false)
        }
        view.setBackgroundColor(Color.TRANSPARENT)
        view.isVerticalScrollBarEnabled = false
        view.webViewClient = client
        view.webChromeClient = chrome
        WebViewCompat.addWebMessageListener(view, ChatPage.BRIDGE, setOf(origin)) { _, message, source, isMainFrame, _ ->
            if (isMainFrame && ChatPage.origin(source) == origin) ChatEvent.read(message.data)?.let(::receive)
        }
        if (application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) WebView.setWebContentsDebuggingEnabled(true)
        return view
    }

    fun receive(event: ChatEvent) {
        when (event) {
            ChatEvent.Loaded -> {
                val destination = pendingDestination
                pendingDestination = null
                run(ChatCommand.boot(jwt, attributes, tag, scheme, screen?.isShown == true, destination, insets, owesReset))
                pageBooted = true
                owesReset = false
                for (moment in moments) run(ChatCommand.track(moment.id, moment.name))
            }
            ChatEvent.Ready -> {
                main.removeCallbacks(giveUp)
                loading = Loading.READY
            }
            is ChatEvent.Unread -> unread = event.count
            ChatEvent.Close -> dismiss()
            is ChatEvent.Tracked -> moments.removeAll { it.id == event.id }
            is ChatEvent.File -> screen?.share(event)
        }
    }

    private fun send(command: JSONObject) {
        if (pageBooted) run(command)
    }

    private fun run(command: JSONObject) {
        webView?.evaluateJavascript(ChatPage.script(command), null)
    }

    private fun sendContext() = send(ChatCommand.context(tag, scheme))

    private var owesReset: Boolean
        get() = preferences.getBoolean("reset.$key", false)
        set(value) = preferences.edit().apply { if (value) putBoolean("reset.$key", true) else remove("reset.$key") }.apply()

    /** The app's own language, which the app may have set apart from the phone's. */
    val tag: String get() = language ?: (screen ?: application).resources.configuration.locales[0].toLanguageTag()

    private val scheme: String?
        get() = when (appearance) {
            FellixAppearance.SYSTEM -> null
            FellixAppearance.LIGHT -> "light"
            FellixAppearance.DARK -> "dark"
        }

    fun openOutside(url: Uri) {
        if (!ChatPage.opensOutside(url) || FellixChat.linkHandler?.onLink(url) == true) return
        val context = screen ?: application
        val intent = Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No app on this phone opens such a link.
        }
    }

    private val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (ChatPage.origin(request.url) == origin) return false
            openOutside(request.url)
            return true
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) fail()
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame) fail()
        }

        /** Android ends the page's process to free memory. Unhandled, it ends the whole app. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view !== webView) return true
            screen?.detach()
            dropWebView()
            pageBooted = false
            main.removeCallbacks(giveUp)
            loading = Loading.IDLE
            if (screen != null) {
                load()
                screen?.attach()
            }
            return true
        }
    }

    private val chrome = object : WebChromeClient() {
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, result: Message): Boolean {
            // The address of a new window is only known once a web view is there to load it.
            val asker = WebView(application)
            asker.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    openOutside(request.url)
                    main.post(asker::destroy)
                    return true
                }
            }
            (result.obj as WebView.WebViewTransport).webView = asker
            result.sendToTarget()
            return true
        }

        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
            screen?.chooseFile(callback, params) ?: false
    }

    companion object {
        /** Longer than a slow phone needs on a slow network; past it the person is offered a retry. */
        const val LOAD_DEADLINE_MS = 20_000L
        const val MOMENTS_KEPT = 50
    }
}
