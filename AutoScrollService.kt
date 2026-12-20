package com.example.reelautoscroll

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Kaam:
 *  1. Har ~400ms screen check karta hai (sirf Instagram / YouTube).
 *  2. Ad dikhe ("Sponsored", "Install now" ...) -> turant agli reel.
 *  3. Video ka end detect karta hai: screenshot ke neeche wali patli progress bar padhta hai.
 *     Bar ~full ho jaye ya full se wapas shuru ho jaye (loop) -> agli reel.
 */
class AutoScrollService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE) }

    private var videoStartAt = 0L
    private var prevProgress = 0f
    private var barSeen = false
    private var wasActive = false
    private var screenshotBusy = false

    private class Found {
        var ad = false
        var reels = false
    }

    private val ticker = object : Runnable {
        override fun run() {
            try {
                tick()
            } catch (e: Exception) {
                Log.e(TAG, "tick error", e)
            }
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        resetState()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Koi bhi scroll (hamara ya user ka) -> nayi video maano, state reset
        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) resetState()
    }

    // ---------------------------------------------------------------- main loop

    private fun tick() {
        if (!prefs.getBoolean(Prefs.ENABLED, false)) {
            wasActive = false
            return
        }
        val now = SystemClock.elapsedRealtime()
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()
        if (root == null || pkg !in TARGETS) {
            wasActive = false
            return
        }

        val found = Found()
        walk(root, found)
        if (prefs.getBoolean(Prefs.REELS_ONLY, true) && !found.reels) {
            wasActive = false
            return
        }

        if (!wasActive) {            // abhi Reels/Shorts screen me aaye
            wasActive = true
            resetState()
            return
        }
        if (now - videoStartAt < SETTLE_MS) return

        if (prefs.getBoolean(Prefs.SKIP_ADS, true) && found.ad) {
            swipeNext("ad")
            return
        }

        val fallbackMs = prefs.getInt(Prefs.FALLBACK_SEC, 0) * 1000L
        if (fallbackMs > 0 && !barSeen && now - videoStartAt > fallbackMs) {
            swipeNext("fallback timer")
            return
        }

        grabProgress()
    }

    // ---------------------------------------------------------------- ad / reels screen detection

    private fun walk(node: AccessibilityNodeInfo?, out: Found, depth: Int = 0) {
        if (node == null || depth > 40) return
        if (!node.isVisibleToUser) return

        val id = node.viewIdResourceName?.lowercase()
        if (id != null && REEL_ID_HINTS.any { id.contains(it) }) out.reels = true

        val t = node.text?.toString()
        val d = node.contentDescription?.toString()
        if ((t != null && looksLikeAd(t)) || (d != null && looksLikeAd(d))) out.ad = true

        for (i in 0 until node.childCount) {
            walk(node.getChild(i), out, depth + 1)
        }
    }

    private fun looksLikeAd(raw: String): Boolean {
        val s = raw.trim().lowercase()
        if (s.isEmpty() || s.length > 40) return false
        return s == "ad" || s == "ads" ||
            s.startsWith("ad ·") || s.startsWith("ad •") ||
            s.startsWith("sponsored") ||
            s.startsWith("प्रायोजित") || s == "विज्ञापन" ||
            s in CTA_WORDS
    }

    // ---------------------------------------------------------------- video end detection

    private fun grabProgress() {
        if (screenshotBusy) return
        screenshotBusy = true
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(shot: ScreenshotResult) {
                var progress = 0f
                try {
                    val hw = Bitmap.wrapHardwareBuffer(shot.hardwareBuffer, shot.colorSpace)
                    if (hw != null) {
                        val bmp = hw.copy(Bitmap.Config.ARGB_8888, false)
                        hw.recycle()
                        if (bmp != null) {
                            progress = findProgress(bmp)
                            bmp.recycle()
                        }
                    }
                    shot.hardwareBuffer.close()
                } catch (e: Exception) {
                    Log.e(TAG, "screenshot error", e)
                }
                screenshotBusy = false
                onProgress(progress)
            }

            override fun onFailure(errorCode: Int) {
                screenshotBusy = false
            }
        })
    }

    private fun onProgress(p: Float) {
        val now = SystemClock.elapsedRealtime()
        if (now - videoStartAt < SETTLE_MS) return  // screenshot ke dauran scroll ho gaya

        val has = p > 0.015f
        if (has && !barSeen) {
            barSeen = true
            debugToast("Progress bar mila ✓")
        }

        val reachedEnd = has && p >= 0.96f && now - videoStartAt > MIN_VIDEO_MS
        val looped = prevProgress >= 0.80f && (!has || p < prevProgress - 0.5f)
        prevProgress = if (has) p else 0f

        if (reachedEnd || looped) swipeNext("video khatam")
    }

    /** Neeche ke ~28% hisse me patli, left se shuru hone wali laal ya safed line dhundta hai. */
    private fun findProgress(bmp: Bitmap): Float {
        val w = bmp.width
        val h = bmp.height
        val top = (h * 0.72f).toInt()
        val rows = h - top
        if (rows <= 12 || w <= 0) return 0f

        val buf = IntArray(w)
        val red = IntArray(rows)
        val white = IntArray(rows)
        for (i in 0 until rows) {
            bmp.getPixels(buf, 0, w, 0, top + i, w, 1)
            red[i] = leftRun(buf) { isRed(it) }
            white[i] = leftRun(buf) { isWhite(it) }
        }
        return maxOf(bestThin(red), bestThin(white)).toFloat() / w
    }

    /** Sabse lambi "patli" line (upar/neeche ki rows me utni lambi nahi honi chahiye). */
    private fun bestThin(runs: IntArray): Int {
        var best = 0
        for (i in runs.indices) {
            val r = runs[i]
            if (r <= best) continue
            val above = runs.getOrElse(i - 5) { 0 }
            val below = runs.getOrElse(i + 5) { 0 }
            if (above < r / 2 && below < r / 2) best = r
        }
        return best
    }

    private inline fun leftRun(px: IntArray, match: (Int) -> Boolean): Int {
        val w = px.size
        val margin = (w * 0.03f).toInt()
        var x = 0
        while (x < margin && !match(px[x])) x++
        if (x >= margin) return 0
        var last = x
        var i = x
        var gap = 0
        while (i < w) {
            if (match(px[i])) {
                last = i
                gap = 0
            } else if (++gap > 3) {
                break
            }
            i++
        }
        return last + 1
    }

    private fun isRed(p: Int) = Color.red(p) > 190 && Color.green(p) < 70 && Color.blue(p) < 70
    private fun isWhite(p: Int) = Color.red(p) > 235 && Color.green(p) > 235 && Color.blue(p) > 235

    // ---------------------------------------------------------------- actions

    private fun resetState() {
        videoStartAt = SystemClock.elapsedRealtime()
        prevProgress = 0f
        barSeen = false
    }

    private fun swipeNext(reason: String) {
        debugToast("Scroll → $reason")
        resetState()
        val dm = resources.displayMetrics
        val x = dm.widthPixels * 0.5f
        val path = Path().apply {
            moveTo(x, dm.heightPixels * 0.75f)
            lineTo(x, dm.heightPixels * 0.30f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 220)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun debugToast(msg: String) {
        Log.d(TAG, msg)
        if (prefs.getBoolean(Prefs.DEBUG, false)) {
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "ReelAutoScroll"
        private const val POLL_MS = 400L       // screenshot ki limit ~333ms hai
        private const val SETTLE_MS = 1300L    // swipe ke baad itna wait
        private const val MIN_VIDEO_MS = 2000L

        private val TARGETS = setOf("com.instagram.android", "com.google.android.youtube")
        private val REEL_ID_HINTS = listOf("clips_viewer", "clips_", "reel_", "shorts")
        private val CTA_WORDS = setOf(
            "install now", "install", "learn more", "shop now", "sign up", "book now",
            "apply now", "get offer", "download now", "order now", "watch more",
            "get quote", "contact us"
        )
    }
}
