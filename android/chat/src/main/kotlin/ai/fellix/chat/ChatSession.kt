package ai.fellix.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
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
import java.util.Locale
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
    private val loadEarly = Runnable { if (isInFront()) load() }
    var jwtProvider: FellixUserJwtProvider? = null
    var jwt: String? = null
        private set

    /** Moves on with each sign-in and sign-out, so a token asked for one person is never given to the next. */
    private var signIns = 0
    private var pages = 0
    private val attributes = LinkedHashMap<String, Any?>()
    private val moments = ArrayDeque<Moment>()
    private var language: String? = options.language
    private var pageBooted = false
    private var pendingDestination: FellixDestination? = null
    private var insets = ChatInsets()
    private var screen: ChatActivity? = null

    val launcher = ChatLauncher(application, { words.getString(R.string.fellix_chat_launcher) }, ::preload) { present(it, FellixDestination.Chat) }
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
    val isPresented: Boolean get() = screen?.isFinishing == false

    // What the app says

    fun login(token: String) {
        if (jwt == token) return
        // What the app said about one person is not true of the next.
        if (jwt?.let { ChatToken(it).subject != ChatToken(token).subject } == true) attributes.clear()
        jwt = token
        signIns++
        send(ChatCommand.identify(token))
    }

    fun logout() {
        jwt = null
        signIns++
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
        launcher.describe()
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
        // The screen that is closing takes a while to go; a new one opens over it.
        if (isPresented) return
        val intent = Intent(context, ChatActivity::class.java)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun dismiss() {
        screen?.finish()
    }

    fun screenOpened(activity: ChatActivity) {
        screen = activity
        // Reached after the system restored the activity in a new process, where nothing was loaded yet.
        load()
    }

    /** The screen that was replaced stops after the new one has started, and must not hide it. */
    fun screenShown(activity: ChatActivity, visible: Boolean) {
        if (screen === activity) send(ChatCommand.visibility(visible))
    }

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

    /**
     * The first web view of a process holds the main thread, so it waits until the app has drawn its own screen. An app
     * started in the background, for a push or a job, loads nothing.
     */
    fun preload() {
        if (!options.preloads || loading != Loading.IDLE) return
        main.removeCallbacks(loadEarly)
        main.postDelayed(loadEarly, PRELOAD_DELAY_MS)
    }

    private fun isInFront(): Boolean {
        val state = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(state)
        return state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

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
        main.removeCallbacks(loadEarly)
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
                pageBooted = false
                pages++
                val provider = jwtProvider
                if (provider != null && jwt?.let { ChatToken(it).isExpired() } == true) renew(provider) else boot()
            }
            ChatEvent.Ready -> {
                if (loading != Loading.LOADING) return
                main.removeCallbacks(giveUp)
                loading = Loading.READY
            }
            is ChatEvent.Unread -> unread = event.count
            ChatEvent.Close -> dismiss()
            is ChatEvent.Tracked -> moments.removeAll { it.id == event.id }
            is ChatEvent.File -> screen?.share(event)
        }
    }

    private fun boot() {
        if (loading == Loading.FAILED) return
        val destination = pendingDestination
        pendingDestination = null
        run(ChatCommand.boot(jwt, attributes, tag, scheme, screen?.isShown == true, destination, insets, owesReset))
        pageBooted = true
        owesReset = false
        for (moment in moments) run(ChatCommand.track(moment.id, moment.name))
    }

    /** The page came back after the token ran out, as it does when Android ended its process in a long-running app. */
    private fun renew(provider: FellixUserJwtProvider) {
        val asked = signIns
        val page = pages
        var answered = false
        val finish = { next: String? ->
            if (!answered && page == pages) {
                answered = true
                if (next != null && asked == signIns) jwt = next
                boot()
            }
        }
        main.postDelayed({ finish(null) }, RENEWAL_DEADLINE_MS)
        provider.provideUserJwt { next -> main.post { finish(next) } }
    }

    private fun send(command: JSONObject) {
        if (pageBooted) run(command)
    }

    private fun run(command: JSONObject) {
        webView?.evaluateJavascript(ChatPage.script(command), null)
    }

    fun sendContext() = send(ChatCommand.context(tag, scheme))

    private var owesReset: Boolean
        get() = preferences.getBoolean("reset.$key", false)
        set(value) = preferences.edit().apply { if (value) putBoolean("reset.$key", true) else remove("reset.$key") }.apply()

    /** The app's own language, which the app may have set apart from the phone's. */
    val tag: String get() = language ?: (screen ?: application).resources.configuration.locales[0].toLanguageTag()

    private val words: Context
        get() = application.createConfigurationContext(Configuration().apply {
            fontScale = 0f
            setLocale(Locale.forLanguageTag(tag))
        })

    /** Told and not left to the page: a web view takes its own look from the theme of the app, not from the phone. */
    val isDark: Boolean
        get() = when (appearance) {
            FellixAppearance.LIGHT -> false
            FellixAppearance.DARK -> true
            FellixAppearance.SYSTEM -> (screen ?: application).resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }

    private val scheme: String get() = if (isDark) "dark" else "light"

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
            // A frame inside the page, such as a video in a help article. Only the page itself can speak to the app.
            if (!request.isForMainFrame && request.url.scheme?.lowercase() in setOf("https", "http", "about")) return false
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
        const val PRELOAD_DELAY_MS = 1_500L
        const val MOMENTS_KEPT = 50

        /** The app has this long to answer with a new token; then the chat opens with the one it has. */
        const val RENEWAL_DEADLINE_MS = 10_000L
    }
}
