package com.sahayak.health.app

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.sahayak.health.core.GuardVerdict
import com.sahayak.health.core.Lang
import com.sahayak.health.core.PhoneGoal
import com.sahayak.health.core.Recipes
import com.sahayak.health.core.ScreenGuard
import com.sahayak.health.core.ScreenPrompt
import com.sahayak.health.core.UiAction
import com.sahayak.health.core.UiEl

/**
 * Healix's in-app agent. It acts only while a task that the person started in Healix
 * is running (at most [MAX_SECONDS] seconds and [MAX_STEPS] steps), shows a banner
 * with a Stop button on top of the other app the whole time, and does nothing at all
 * otherwise. Each step: read the screen, let the recipe or the model pick one action,
 * let [ScreenGuard] check it, then tap, type, scroll or go back.
 */
class HealixAccessibility : AccessibilityService() {

    interface Listener {
        fun onStep(line: String)
        fun onFinished(ok: Boolean, say: String)
    }

    companion object {
        const val MAX_STEPS = 10
        const val MAX_SECONDS = 60
        @Volatile var instance: HealixAccessibility? = null
            private set
        @Volatile private var pending: Pair<PhoneGoal, Listener>? = null

        /** Starts [goal]; the app should already be opening. False when the service is off. */
        fun start(goal: PhoneGoal, listener: Listener): Boolean {
            val s = instance
            if (s == null) { pending = goal to listener; return false }
            s.main.post { s.begin(goal, listener) }
            return true
        }

        fun stopTask() { instance?.let { s -> s.main.post { s.finish(false, Lang.t(s.goal?.hindi == true, "Stopped.", "रोक दिया।")) } } }
        val running: Boolean get() = instance?.goal != null
    }

    private val main = Handler(Looper.getMainLooper())
    private var goal: PhoneGoal? = null
    private var listener: Listener? = null
    private var startedAt = 0L
    private var steps = 0
    private var waits = 0
    private var fails = 0
    private val done = ArrayList<String>()
    private var thinking = false
    private var lastSignature = ""
    private var sameScreen = 0
    private var banner: View? = null
    private var bannerText: TextView? = null

    override fun onServiceConnected() {
        instance = this
        pending?.let { (g, l) -> pending = null; main.post { begin(g, l) } }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        hideBanner()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Nothing happens unless a task the person started is running.
        val g = goal ?: return
        if (event?.packageName?.toString() != g.pkg) return
        schedule(450)
    }

    private fun begin(g: PhoneGoal, l: Listener) {
        if (goal != null) finish(false, Lang.t(g.hindi, "Stopped the earlier task.", "पिछला काम रोक दिया।"))
        goal = g; listener = l
        startedAt = SystemClock.elapsedRealtime()
        steps = 0; waits = 0; fails = 0; done.clear(); thinking = false; lastSignature = ""; sameScreen = 0
        showBanner(Lang.t(g.hindi, "Healix is working in ${g.appLabel}", "हीलिक्स ${g.appLabel} में काम कर रही है"))
        schedule(1200)
    }

    private val tick = Runnable { step() }
    private fun schedule(ms: Long) { main.removeCallbacks(tick); main.postDelayed(tick, ms) }

    private fun step() {
        val g = goal ?: return
        if (thinking) return
        if (SystemClock.elapsedRealtime() - startedAt > MAX_SECONDS * 1000L) {
            finish(false, Lang.t(g.hindi, "This took too long, so I stopped. The rest is yours.", "बहुत देर लगी, इसलिए मैं रुक गई। आगे आप कर लीजिए।"))
            return
        }
        val root = rootInActiveWindow
        if (root == null || root.packageName?.toString() != g.pkg) {
            if (++waits > 12) finish(false, Lang.t(g.hindi, "${g.appLabel} didn't open in time.", "${g.appLabel} समय पर नहीं खुला।"))
            else schedule(700)
            return
        }
        val (els, nodes) = readScreen(root)
        val sig = els.joinToString("|") { it.label.take(20) }.hashCode().toString()
        if (sig == lastSignature) sameScreen++ else { sameScreen = 0; lastSignature = sig }

        val fromRecipe = Recipes.next(g, els, steps)
        if (fromRecipe == UiAction.Wait) { if (++waits > 14) fallToModel(g, els, nodes) else schedule(600); return }
        if (fromRecipe != null) { perform(g, fromRecipe, nodes); return }
        fallToModel(g, els, nodes)
    }

    private fun fallToModel(g: PhoneGoal, els: List<UiEl>, nodes: Map<Int, AccessibilityNodeInfo>) {
        if (steps >= MAX_STEPS) { finish(false, Lang.t(g.hindi, "I took $steps steps and stopped there. The rest is yours.", "$steps कदम के बाद मैं रुक गई। आगे आप कर लीजिए।")); return }
        if (EngineHolder.engine == null) {
            finish(false, Lang.t(g.hindi, "I opened ${g.appLabel}, but I need a model loaded to go further.", "${g.appLabel} खोल दिया, पर आगे के लिए मॉडल लोड होना चाहिए।"))
            return
        }
        if (els.isEmpty()) { schedule(700); return }
        thinking = true
        setBanner(Lang.t(g.hindi, "Healix is reading the screen…", "हीलिक्स स्क्रीन पढ़ रही है…"))
        val prompt = ScreenPrompt.prompt(g, els, done)
        EngineHolder.run({ e -> e.generate(prompt, maxTokens = 48, grammar = ScreenPrompt.GRAMMAR).text }) { r ->
            thinking = false
            if (goal !== g) return@run
            val action = r.getOrNull()?.let { ScreenPrompt.parse(it, els, g) }
            if (action == null) { finish(false, Lang.t(g.hindi, "I couldn't work out the next step. The rest is yours.", "अगला कदम समझ नहीं आया। आगे आप कर लीजिए।")); return@run }
            perform(g, action, nodes)
        }
    }

    private fun perform(g: PhoneGoal, a: UiAction, nodes: Map<Int, AccessibilityNodeInfo>) {
        when (val v = ScreenGuard.check(a, g)) {
            is GuardVerdict.Yours -> { finish(false, v.why); return }
            GuardVerdict.Ok -> {}
        }
        if (a is UiAction.Done) { finish(true, a.say); return }
        if (a == UiAction.Wait) { schedule(600); return }
        if (sameScreen >= 3) { finish(false, Lang.t(g.hindi, "The screen stopped changing, so I stopped. The rest is yours.", "स्क्रीन बदलना बंद हो गई, इसलिए मैं रुक गई।")); return }
        val ok = when (a) {
            is UiAction.Tap -> nodes[a.el.n]?.let { click(it) } ?: false
            is UiAction.Type -> nodes[a.el.n]?.let { type(it, a.text, a.submit) } ?: false
            is UiAction.Scroll -> nodes.values.firstOrNull { it.isScrollable }?.performAction(
                if (a.down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) ?: false
            UiAction.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            else -> false
        }
        steps++
        val line = ScreenPrompt.describe(a, g.hindi)
        done += line
        setBanner(line)
        listener?.onStep(if (ok) line else Lang.t(g.hindi, "Couldn't: ", "नहीं हो पाया: ") + line)
        if (!ok) fails++
        if (fails >= 2) {
            finish(false, Lang.t(g.hindi, "${g.appLabel} didn't respond to my taps. The rest is yours.", "${g.appLabel} ने टैप नहीं माने। आगे आप कर लीजिए।"))
            return
        }
        schedule(900)
    }

    private fun finish(ok: Boolean, say: String) {
        if (goal == null) return
        goal = null
        main.removeCallbacks(tick)
        hideBanner()
        val l = listener
        listener = null
        l?.onFinished(ok, say)
    }

    // --- reading and acting ----------------------------------------------------------------

    /** The visible, meaningful elements, numbered, with their nodes (kept to act on). */
    private fun readScreen(root: AccessibilityNodeInfo): Pair<List<UiEl>, Map<Int, AccessibilityNodeInfo>> {
        val els = ArrayList<UiEl>()
        val nodes = HashMap<Int, AccessibilityNodeInfo>()
        val r = Rect()
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 30 || els.size >= 60) return
            if (!n.isVisibleToUser) return
            val text = (n.text ?: "").toString().trim()
            val desc = (n.contentDescription ?: "").toString().trim()
            val editable = n.isEditable
            if ((text.isNotEmpty() || desc.isNotEmpty() || editable) && (n.isClickable || editable || n.isScrollable || text.isNotEmpty())) {
                n.getBoundsInScreen(r)
                if (r.width() > 4 && r.height() > 4) {
                    val num = els.size
                    els += UiEl(num, text.take(120), desc.take(160), n.viewIdResourceName ?: "", (n.className ?: "").toString(),
                        n.isClickable, editable, n.isScrollable, r.top, r.left)
                    nodes[num] = n
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        // A plain scrollable list with no text still matters for scrolling.
        if (nodes.values.none { it.isScrollable }) findScrollable(root, 0)?.let { s ->
            val num = els.size
            els += UiEl(num, "", "list", "", (s.className ?: "").toString(), false, false, true); nodes[num] = s
        }
        return els to nodes
    }

    private fun findScrollable(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 25) return null
        if (n.isScrollable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) n.getChild(i)?.let { c -> findScrollable(c, depth + 1)?.let { return it } }
        return null
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        var hops = 0
        while (n != null && hops < 8) {
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent; hops++
        }
        return false
    }

    private fun type(node: AccessibilityNodeInfo, text: String, submit: Boolean): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok && submit) imeEnter(node)
        return ok
    }

    /** Presses the keyboard's search/enter key (Android 11+); older phones need a tap on the search button. */
    private fun imeEnter(node: AccessibilityNodeInfo) {
        try {
            val cls = Class.forName("android.view.accessibility.AccessibilityNodeInfo\$AccessibilityAction")
            val action = cls.getField("ACTION_IME_ENTER").get(null)
            val id = cls.getMethod("getId").invoke(action) as Int
            node.performAction(id)
        } catch (_: Throwable) {}
    }

    // --- banner with Stop, on top of the other app ------------------------------------------

    private fun showBanner(text: String) {
        hideBanner()
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val d = resources.displayMetrics.density
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.setGravity(Gravity.CENTER_VERTICAL)
            row.setPadding((16 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
            row.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xF2312E81.toInt(), 0xF20F766E.toInt()))
                .apply { setCornerRadius(28 * d) }
            row.elevation = 10 * d
            val dot = View(this)
            dot.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(0xFF5EEAD4.toInt()) }
            row.addView(dot, LinearLayout.LayoutParams((9 * d).toInt(), (9 * d).toInt()).apply { rightMargin = (10 * d).toInt() })
            dot.animate().alpha(0.25f).setDuration(700).withEndAction(object : Runnable {
                override fun run() { if (banner != null) dot.animate().alpha(if (dot.alpha < 0.5f) 1f else 0.25f).setDuration(700).withEndAction(this).start() }
            }).start()
            val t = TextView(this)
            t.text = text
            t.textSize = 14f
            t.setTextColor(0xFFFFFFFF.toInt())
            t.maxLines = 2
            row.addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val stop = TextView(this)
            stop.text = Lang.t(goal?.hindi == true, "Stop", "रोकें")
            stop.textSize = 14f
            stop.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            stop.setTextColor(0xFF312E81.toInt())
            stop.gravity = Gravity.CENTER
            stop.background = GradientDrawable().apply { setColor(0xFFFFFFFF.toInt()); setCornerRadius(18 * d) }
            stop.setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            stop.setOnClickListener { finish(false, Lang.t(goal?.hindi == true, "Stopped. The rest is yours.", "रोक दिया। आगे आप कर लीजिए।")) }
            row.addView(stop)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT)
            lp.gravity = Gravity.BOTTOM
            lp.x = 0; lp.y = (96 * d).toInt()
            lp.horizontalMargin = 0.04f
            wm.addView(row, lp)
            row.translationY = 60 * d; row.alpha = 0f
            row.animate().translationY(0f).alpha(1f).setDuration(260).start()
            banner = row; bannerText = t
        } catch (_: Throwable) { banner = null }
    }

    private fun setBanner(text: String) { bannerText?.text = text }

    private fun hideBanner() {
        val b = banner ?: return
        banner = null; bannerText = null
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(b) } catch (_: Throwable) {}
    }
}
