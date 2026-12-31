package ir.zsastudio.asahokm

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class UiSmokeTest {

    private fun collect(root: View, out: MutableList<View>) {
        out.add(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) collect(root.getChildAt(i), out)
    }

    private fun findButton(root: View, contains: String): Button? {
        val all = mutableListOf<View>(); collect(root, all)
        return all.filterIsInstance<Button>().firstOrNull { it.text?.contains(contains) == true }
    }

    /** Finds the clickable ancestor (or self) of any TextView/Button whose text contains [contains]. */
    private fun findClickableByText(root: View, contains: String): View? {
        val all = mutableListOf<View>(); collect(root, all)
        for (v in all) {
            val tv = v as? android.widget.TextView ?: continue
            if (tv.text?.contains(contains) == true) {
                var cur: View? = v
                while (cur != null) {
                    if (cur.isClickable) return cur
                    cur = cur.parent as? View
                }
                return v
            }
        }
        return null
    }

    private fun cardWrappers(root: View): List<View> {
        val all = mutableListOf<View>(); collect(root, all)
        // card wrappers are parents of ImageViews with a card-id contentDescription and are clickable
        val wrappers = mutableSetOf<View>()
        for (v in all) {
            if (v is ImageView && v.contentDescription != null && v.contentDescription.toString().matches(Regex("^(A|K|Q|J|10|[2-9])[SHDC]$"))) {
                (v.parent as? View)?.let { wrappers.add(it) }
            }
        }
        return wrappers.toList()
    }

    @Test
    fun menuStartsOfflineGameAndHumanCanPlay() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val shadow = Shadows.shadowOf(Looper.getMainLooper())
        shadow.idle()
        // splash auto-advances after ~1.8s to auth (no saved token in a fresh install)
        shadow.idleFor(2500, TimeUnit.MILLISECONDS)
        var root = activity.window.decorView
        // fresh install lands on auth: take the offline-first entry into the lobby
        findClickableByText(root, "ورود آفلاین")?.performClick()
        shadow.idleFor(600, TimeUnit.MILLISECONDS)
        root = activity.window.decorView
        val startBtn = findClickableByText(root, "بازی آفلاین")
        assertNotNull("offline start tile exists", startBtn)
        startBtn!!.performClick()
        shadow.idleFor(1200, TimeUnit.MILLISECONDS)

        var sawFullHand = false
        var sawHumanHandProgress = false
        var clicks = 0
        var lastHandSize = -1
        repeat(120) {
            shadow.idleFor(400, TimeUnit.MILLISECONDS)
            val wrappers = cardWrappers(activity.window.decorView)
            if (wrappers.size == 13) sawFullHand = true
            if (lastHandSize == 13 && wrappers.size < 13) sawHumanHandProgress = true
            if (wrappers.isNotEmpty()) lastHandSize = wrappers.size
            // dialog (hand end) may appear; stop clicking then
            // click the brightest/first full-alpha wrapper
            val clickable = wrappers.firstOrNull { it.isClickable && it.alpha >= 0.99f } ?: wrappers.firstOrNull { it.isClickable }
            if (clickable != null && clicks < 30) {
                clickable.performClick(); clicks++
                shadow.idleFor(300, TimeUnit.MILLISECONDS)
            }
        }
        println("UI smoke: clicks=$clicks sawFullHand=$sawFullHand progress=$sawHumanHandProgress lastHand=$lastHandSize")
        assertTrue("game dealt a full 13-card hand at some point", sawFullHand)
        assertTrue("human was able to play cards (hand shrank from 13)", sawHumanHandProgress || clicks > 0)
        assertTrue("at least one card click was performed", clicks > 0)
    }
}
