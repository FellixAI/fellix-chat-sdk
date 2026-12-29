package ai.fellix.chat

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/** The round chat button on the app's activities, with the unread count on it. */
internal class ChatLauncher(
    private val application: Application,
    private val label: () -> String,
    private val onFront: (Activity) -> Unit,
    private val onTap: (Activity) -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private var visible = false
    private var bottomPadding = 0
    private var badge = 0
    private var current = WeakReference<Activity>(null)
    private var holder: FrameLayout? = null
    private var count: TextView? = null
    private var button: ImageButton? = null
    private var paintedDark: Boolean? = null

    /** A screen that handles the look itself, as React Native's does, is not made again and tells its views nothing. It only draws. */
    private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
        paint()
        true
    }

    init {
        application.registerActivityLifecycleCallbacks(this)
    }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        detach()
        current.get()?.let(::attach)
    }

    fun setBottomPadding(dp: Int) {
        bottomPadding = dp.coerceAtLeast(0)
        holder?.let(ViewCompat::requestApplyInsets)
    }

    fun setBadge(unread: Int) {
        badge = unread
        describe()
    }

    fun remove() {
        application.unregisterActivityLifecycleCallbacks(this)
        visible = false
        detach()
    }

    override fun onActivityResumed(activity: Activity) {
        onFront(activity)
        if (current.get() === activity && holder != null) return
        current = WeakReference(activity)
        detach()
        attach(activity)
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (current.get() !== activity) return
        current.clear()
        detach()
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

    private fun detach() {
        holder?.let { (it.parent as? ViewGroup)?.removeView(it) }
        holder = null
        count = null
        button = null
        paintedDark = null
    }

    private fun paint() {
        val button = button ?: return
        val dark = button.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        if (dark == paintedDark) return
        paintedDark = dark
        (button.background as GradientDrawable).setColor(if (dark) Color.WHITE else Color.rgb(23, 23, 23))
        button.setColorFilter(if (dark) Color.rgb(23, 23, 23) else Color.WHITE)
    }

    private fun attach(activity: Activity) {
        if (!visible || activity is ChatActivity) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val density = activity.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).roundToInt()
        val button = ImageButton(activity).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
            setImageResource(R.drawable.fellix_chat_bubble)
            elevation = px(6).toFloat()
            setOnClickListener { onTap(activity) }
        }
        val count = TextView(activity).apply {
            background = GradientDrawable().apply {
                cornerRadius = px(10).toFloat()
                setColor(Color.rgb(220, 38, 38))
            }
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            textSize = 12f
            gravity = Gravity.CENTER
            minWidth = px(20)
            setPadding(px(5), 0, px(5), 0)
            elevation = px(7).toFloat()
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val holder = FrameLayout(activity).apply {
            // Room for the shadow, which the app's own content would cut at the edge of this view.
            clipToPadding = false
            setPadding(px(12), px(12), px(12), px(16))
            // The app may take this view away with its whole content, and only then is the window's observer still at hand.
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = view.viewTreeObserver.addOnPreDrawListener(beforeDraw)
                override fun onViewDetachedFromWindow(view: View) = view.viewTreeObserver.removeOnPreDrawListener(beforeDraw)
            })
            addView(button, FrameLayout.LayoutParams(px(56), px(56), Gravity.BOTTOM or Gravity.START))
            addView(count, FrameLayout.LayoutParams(WRAP_CONTENT, px(20), Gravity.TOP or Gravity.END))
        }
        content.addView(holder, FrameLayout.LayoutParams(px(84), px(88), Gravity.BOTTOM or Gravity.END).apply { bottomMargin = px(bottomPadding) })
        ViewCompat.setOnApplyWindowInsetsListener(holder) { view, insets ->
            // Nothing to add when the app's own content already stands clear of the system bars.
            val place = IntArray(2).also(content::getLocationInWindow)
            val clear = activity.window.decorView.height - place[1] - content.height
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val params = view.layoutParams as FrameLayout.LayoutParams
            params.bottomMargin = px(bottomPadding) + (bars.bottom - clear).coerceAtLeast(0)
            view.layoutParams = params
            insets
        }
        this.button = button
        this.count = count
        this.holder = holder
        paint()
        describe()
        holder.post { ViewCompat.requestApplyInsets(holder) }
    }

    fun describe() {
        val words = label()
        button?.contentDescription = if (badge == 0) words else "$words, $badge"
        count?.visibility = if (badge == 0) View.GONE else View.VISIBLE
        count?.text = if (badge > 99) "99+" else badge.toString()
            }
}
