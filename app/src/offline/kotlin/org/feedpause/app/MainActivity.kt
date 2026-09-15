package org.feedpause.app

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import org.feedpause.app.NativeUi.action
import org.feedpause.app.NativeUi.allowance
import org.feedpause.app.NativeUi.column
import org.feedpause.app.NativeUi.dp
import org.feedpause.app.NativeUi.duration
import org.feedpause.app.NativeUi.editLimit
import org.feedpause.app.NativeUi.green
import org.feedpause.app.NativeUi.ink
import org.feedpause.app.NativeUi.insetRoot
import org.feedpause.app.NativeUi.label
import org.feedpause.app.NativeUi.lime
import org.feedpause.app.NativeUi.muted
import org.feedpause.app.NativeUi.openSettings
import org.feedpause.app.NativeUi.shape
import org.feedpause.app.NativeUi.space
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Dependency-free APK entry point. The Gradle/Compose build uses src/compose instead. */
class MainActivity : Activity() {
    private lateinit var repo: UsageRepository
    private lateinit var timer: TextView
    private lateinit var status: TextView
    private lateinit var used: TextView
    private lateinit var remainingLabel: TextView
    private lateinit var notes: TextView
    private lateinit var appState: TextView
    private lateinit var ring: NativeUi.Ring
    private val handler = Handler(Looper.getMainLooper())
    private var structure = ""
    private var historyCounter = 0
    private val loop = object : Runnable {
        override fun run() {
            if (++historyCounter % 15 == 0 && !MonitorService.isAlive()) repo.refreshHistory()
            update()
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = UsageRepository.get(this)
        buildScreen()
    }
    override fun onResume() {
        super.onResume()
        repo.refreshHistory()
        handler.removeCallbacks(loop)
        handler.post(loop)
    }
    override fun onPause() { handler.removeCallbacks(loop); super.onPause() }

    private fun buildScreen() {
        val data = repo.dashboard()
        val c = this
        val content = insetRoot(c).apply {
            label("Ⅱ  FeedPause", 22f, green, true)
            space(28)
            label(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d")).uppercase(), 12f, muted, true)
            space(10)
            label("More life.\nLess endless scrolling.", 32f, ink, true)
            space(12)
            label("A daily stopping point for TikTok, chosen by you.", 16f, muted)
            space(24)
            status = label("", 14f, green, true).apply {
                setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
                background = shape(lime, dp(c, 12).toFloat())
            }
            space(18)
            val card = column(c).apply {
                background = shape(android.graphics.Color.WHITE, dp(c, 24).toFloat())
                setPadding(dp(c, 20), dp(c, 24), dp(c, 20), dp(c, 24))
                gravity = Gravity.CENTER_HORIZONTAL
                label("TODAY'S TIKTOK ALLOWANCE", 12f, muted, true)
                space(20)
                val dial = FrameLayout(c)
                ring = NativeUi.Ring(c)
                dial.addView(ring, FrameLayout.LayoutParams(-1, -1))
                val dialText = column(c).apply {
                    gravity = Gravity.CENTER
                    timer = label("30:00", 40f, ink, true)
                    remainingLabel = label("remaining today", 13f, muted)
                }
                dial.addView(dialText, FrameLayout.LayoutParams(-1, -1))
                addView(dial, LinearLayout.LayoutParams(dp(c, 210), dp(c, 210)))
                space(20)
                used = label("", 15f, ink, true).apply { gravity = Gravity.CENTER }
                space(8)
                label("Fresh start every midnight", 13f, muted)
            }
            addView(card, LinearLayout.LayoutParams(-1, -2))
            space(22)
            appState = label("", 16f, ink, true)
            space(8)
            label("The whole TikTok app is timed, including browsing and messages. Lite and browser use aren't covered.", 14f, muted)
            space(22)
            if (!data.limit.configured) {
                action("Set today's allowance") { editLimit(c, repo) { buildScreen(); update() } }
                space(10)
                label("Start with 30 minutes, or choose what works for you. Changes after setup take effect tomorrow.", 14f, muted)
            } else {
                label("YOUR NEXT DAY", 12f, muted, true)
                space(8)
                label(data.limit.pendingMinutes?.let { "${allowance(it)} scheduled for ${data.limit.pendingDay}" }
                    ?: "${allowance(data.limit.minutes)} again tomorrow", 19f, ink, true)
                space(12)
                action("Change tomorrow's allowance", false) { editLimit(c, repo) { buildScreen(); update() } }
                space(8)
                label("Today's allowance is fixed. There is no in-app override after the limit.", 13f, muted)
            }
            space(28)
            label("KEEP YOUR PAUSE WORKING", 12f, muted, true)
            space(12)
            action(if (data.usageAllowed) "✓  Usage access enabled · Review" else "1. Enable usage access", false) { openSettings(c, false) }
            space(10)
            action(if (data.serviceAlive) "✓  TikTok protection connected · Review" else "2. Enable TikTok protection", false) { openSettings(c, true) }
            space(16)
            notes = label("", 14f, muted)
            space(24)
            label("PRIVATE BY DESIGN", 12f, green, true)
            space(8)
            label("Your usage stays on this phone. No account, no uploads, and no reading your screen or messages.", 14f, muted)
            space(12)
            label("You stay in control: Android Settings can disable protection at any time. FeedPause measures app time, not doomscrolling or mental health.", 13f, muted)
        }
        setContentView(ScrollView(c).apply { isFillViewport = true; addView(content) })
        structure = structuralKey(data)
    }

    private fun structuralKey(data: Dashboard) = "${data.limit}|${data.usageAllowed}|${data.serviceAlive}"
    private fun update() {
        val data = repo.dashboard()
        if (structuralKey(data) != structure) buildScreen()
        timer.text = duration(data.remainingMs)
        remainingLabel.text = if (data.blocked) "allowance reached" else "remaining today"
        used.text = "${duration(data.usedMs)} used  ·  ${allowance(data.limit.minutes)} limit"
        ring.progress = data.usedMs.toFloat() / (data.limit.minutes * 60_000f)
        ring.contentDescription = "${duration(data.remainingMs)} TikTok time remaining today"
        status.text = when {
            !data.limit.configured -> "Let's choose your first stopping point"
            !data.installed -> "Protection inactive · TikTok not installed"
            !data.active -> "Protection inactive · Finish setup below"
            data.blocked -> "Protection active · TikTok paused until midnight"
            else -> "Protection active · Your daily pause is ready"
        }
        appState.text = if (data.installed) "TikTok  ·  Daily limit" else "TikTok isn't installed on this phone"
        notes.text = listOfNotNull(data.serviceProblem, data.historyNote,
            if (!data.serviceAlive) "Select FeedPause in Android Accessibility settings. If Android marks it restricted, open FeedPause's App info and allow restricted settings if that option is available." else null).joinToString("\n\n")
    }
}
