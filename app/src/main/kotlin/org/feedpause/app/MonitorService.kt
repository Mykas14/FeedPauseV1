package org.feedpause.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import org.feedpause.app.core.observationSpan
import org.feedpause.app.core.protectionDecision

class MonitorService : AccessibilityService() {
    companion object {
        @Volatile private var heartbeat = 0L
        @Volatile var problem: String? = null
            private set
        fun isAlive() = heartbeat != 0L && SystemClock.elapsedRealtime() - heartbeat < 4_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var repo: UsageRepository
    private var foreground: String? = null
    private var overlay: View? = null
    private var lastWall = 0L
    private var lastElapsed = 0L
    private var observed = false
    private var counting = false
    private var lastRefresh = 0L
    private var connected = false
    private var interrupted = false
    private var eventGeneration = 0L
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            tick()
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                recoverForeground()
            }
        }
    }
    private val loop = object : Runnable {
        override fun run() {
            tick()
            if (connected) handler.postDelayed(this, 500L)
        }
    }

    override fun onServiceConnected() {
        if (connected) return
        repo = UsageRepository.get(this)
        connected = true
        interrupted = false
        recoverForeground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_DATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(receiver, filter)
        handler.post(loop)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!connected || event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val keyboard = android.provider.Settings.Secure.getString(contentResolver,
            android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
        if (pkg == keyboard) return
        // Accessibility overlay events are our own window, not a new foreground app.
        if (overlay != null && pkg == packageName && event.className?.toString() != MainActivity::class.java.name) return
        tick()
        eventGeneration++
        foreground = pkg
        interrupted = false
        tick()
    }

    private fun recoverForeground() {
        val generation = eventGeneration
        repo.refreshHistory {
            if (connected && eventGeneration == generation) {
                foreground = repo.foreground
                tick()
            }
        }
    }

    private fun tick() {
        if (!connected) return
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        if (lastWall != 0L && observed) {
            // A clock change or long system suspension is recovered from Android history, not fabricated.
            observationSpan(lastWall, now, lastElapsed, elapsed)?.let { repo.observe(it.start, it.end, counting) }
        }
        lastWall = now
        lastElapsed = elapsed
        val permission = repo.hasUsageAccess()
        if (elapsed - lastRefresh > 15_000 || !permission) {
            repo.refreshHistory(now)
            lastRefresh = elapsed
        }
        val limit = repo.limit(now)
        val decision = protectionDecision(permission, !repo.queryFailed, limit.configured, interrupted,
            foreground in UsageRepository.TARGETS, repo.isUnlocked(), limit.exhausted(repo.used(now)))
        if (decision.shouldBlock) showBlock()
        else hideBlock()
        observed = decision.ready
        counting = decision.canCount && overlay == null
        problem = when {
            interrupted -> "Monitoring was interrupted. Re-enable FeedPause in Accessibility settings."
            !permission -> "Enable usage access to resume protection."
            repo.queryFailed -> "Usage history is unavailable. Recheck usage access."
            decision.shouldBlock && overlay == null -> "The blocking screen could not open. Re-enable accessibility access."
            else -> null
        }
        heartbeat = elapsed
    }

    private fun showBlock() {
        if (overlay != null) return
        val view = NativeUi.blockScreen(this) { performGlobalAction(GLOBAL_ACTION_HOME) }
        view.isFocusableInTouchMode = true
        view.setOnKeyListener { _, key, event ->
            if (key == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) performGlobalAction(GLOBAL_ACTION_HOME)
                true
            } else false
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        ).apply { title = "FeedPause daily limit" }
        try {
            getSystemService(WindowManager::class.java).addView(view, params)
            overlay = view
            view.requestFocus()
            view.announceForAccessibility("You've reached today's TikTok limit. Access returns at midnight.")
        } catch (_: RuntimeException) { overlay = null }
    }

    private fun hideBlock() {
        overlay?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        overlay = null
    }

    override fun onInterrupt() {
        interrupted = true
        if (connected) tick()
    }

    override fun onUnbind(intent: Intent?): Boolean { stop(); return super.onUnbind(intent) }
    override fun onDestroy() { stop(); super.onDestroy() }
    private fun stop() {
        if (!connected) return
        tick()
        connected = false
        observed = false
        counting = false
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(receiver) }
        hideBlock()
        heartbeat = 0L
        problem = null
    }
}
