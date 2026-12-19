package com.sahayak.health.ui

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView

/**
 * The design's type: Poppins for headings, Inter for everything else. Both ship inside the
 * APK (assets/fonts, SIL Open Font License), so nothing is downloaded. Hindi text falls back
 * to the phone's own Devanagari font.
 */
object Type {
    private var heading: Typeface? = null
    private var headingMedium: Typeface? = null
    private var body: Typeface? = null
    private var bodyBold: Typeface? = null
    private val systemMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private fun load(c: Context, name: String, fallback: Typeface): Typeface =
        try { Typeface.createFromAsset(c.assets, "fonts/$name") } catch (e: Exception) { fallback }

    fun heading(c: Context): Typeface = heading ?: load(c, "Poppins-SemiBold.ttf", Typeface.DEFAULT_BOLD).also { heading = it }
    fun headingMedium(c: Context): Typeface = headingMedium ?: load(c, "Poppins-Medium.ttf", systemMedium).also { headingMedium = it }
    fun body(c: Context): Typeface = body ?: load(c, "Inter-Regular.ttf", Typeface.DEFAULT).also { body = it }
    fun bold(c: Context): Typeface = bodyBold ?: load(c, "Inter-SemiBold.ttf", systemMedium).also { bodyBold = it }

    /** A heading: Poppins SemiBold. */
    fun h(t: TextView): TextView { t.typeface = heading(t.context); return t }

    private fun isOurs(tf: Typeface?) = tf != null && (tf === heading || tf === headingMedium || tf === body || tf === bodyBold)

    /** Gives every text in [v] the design's fonts: bold and medium text gets Inter SemiBold, the rest Inter. */
    fun apply(v: View) {
        if (v is TextView) {
            val tf = v.typeface
            if (!isOurs(tf) && tf !== Typeface.MONOSPACE) {
                val strong = tf != null && (tf.isBold || tf === systemMedium || tf == systemMedium)
                v.typeface = if (strong) bold(v.context) else body(v.context)
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) apply(v.getChildAt(i))
    }

    /** Keeps fonts right for views that are added later (chat messages, results). */
    fun watch(activity: Activity) {
        val root = activity.window.decorView
        root.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() { apply(root) }
        })
    }
}
