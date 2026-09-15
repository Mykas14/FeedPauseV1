package org.feedpause.app

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.os.Handler
import android.os.Looper
import org.feedpause.app.core.*
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

data class Dashboard(
    val limit: LimitState, val usedMs: Long, val installed: Boolean,
    val usageAllowed: Boolean, val serviceAlive: Boolean,
    val historyNote: String?, val serviceProblem: String?
) {
    val active get() = limit.configured && installed && usageAllowed && serviceAlive && serviceProblem == null
    val remainingMs get() = (limit.minutes * 60_000L - usedMs).coerceAtLeast(0)
    val blocked get() = limit.exhausted(usedMs)
}

class UsageRepository private constructor(private val context: Context) {
    companion object {
        // Standard TikTok's international and Southeast Asian package variants; no Lite packages.
        val TARGETS = setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
        @Volatile private var instance: UsageRepository? = null
        fun get(context: Context): UsageRepository = instance ?: synchronized(this) {
            instance ?: UsageRepository(context.applicationContext).also { instance = it }
        }
    }

    private val prefs = context.getSharedPreferences("feedpause", Context.MODE_PRIVATE)
    private var live = readSpans("live")
    private var covered = readSpans("covered")
    private var history = readSpans("history")
    var foreground: String? = null
        private set
    private var historyNote: String? = "Earlier usage will be checked when usage access is enabled."
    var queryFailed = true
        private set
    private val historyWorker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var loading = false
    private val pendingCallbacks = mutableListOf<() -> Unit>()

    private fun readSpans(key: String): List<Span> = runCatching {
        val array = JSONArray(prefs.getString(key, "[]"))
        (0 until array.length()).map { i -> array.getJSONArray(i).let { Span(it.getLong(0), it.getLong(1)) } }
    }.getOrDefault(emptyList())

    private fun encode(spans: List<Span>): String = JSONArray().apply {
        spans.forEach { put(JSONArray().put(it.start).put(it.end)) }
    }.toString()

    private fun persist(now: Long) {
        val oldest = dayStart(now, ZoneId.systemDefault()) - 172_800_000L
        live = Intervals.clip(live, oldest, now)
        covered = Intervals.clip(covered, oldest, now)
        history = Intervals.clip(history, oldest, now)
        prefs.edit().putString("live", encode(live)).putString("covered", encode(covered))
            .putString("history", encode(history)).apply()
    }

    fun hasUsageAccess(): Boolean = context.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

    fun isUnlocked(): Boolean = context.getSystemService(PowerManager::class.java).isInteractive &&
        !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun installed(): Boolean = TARGETS.any { pkg ->
        @Suppress("DEPRECATION")
        runCatching { context.packageManager.getApplicationInfo(pkg, 0).enabled }.getOrDefault(false)
    }

    fun limit(now: Long = System.currentTimeMillis()): LimitState {
        val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        val savedDay = runCatching { LocalDate.parse(prefs.getString("day", null)) }.getOrDefault(today)
        val pendingDate = prefs.getString("pendingDay", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val old = LimitState(savedDay, prefs.getInt("minutes", 30), prefs.getBoolean("configured", false),
            if (prefs.contains("pendingMinutes")) prefs.getInt("pendingMinutes", 30) else null, pendingDate)
        return old.rollTo(today).also { if (it != old) saveLimit(it) }
    }

    private fun saveLimit(state: LimitState) {
        prefs.edit().putString("day", state.day.toString()).putInt("minutes", state.minutes)
            .putBoolean("configured", state.configured).apply {
                if (state.pendingMinutes != null && state.pendingDay != null) {
                    putInt("pendingMinutes", state.pendingMinutes).putString("pendingDay", state.pendingDay.toString())
                } else { remove("pendingMinutes"); remove("pendingDay") }
            }.commit()
    }

    fun chooseLimit(minutes: Int) {
        val today = LocalDate.now()
        saveLimit(limit().choose(minutes, today))
    }

    /** Live observation is authoritative for its covered interval, including time behind the block. */
    fun observe(start: Long, end: Long, counting: Boolean) {
        if (end <= start) return
        covered = Intervals.merge(covered + Span(start, end))
        if (counting) live = Intervals.merge(live + Span(start, end))
        persist(end)
    }

    fun refreshHistory(now: Long = System.currentTimeMillis(), completed: (() -> Unit)? = null) {
        if (!hasUsageAccess()) {
            historyNote = "Usage access is off. Protection is inactive."
            queryFailed = true
            completed?.invoke()
            return
        }
        completed?.let { pendingCallbacks.add(it) }
        if (loading) return
        loading = true
        // Android history can be large. Read it off the main thread so the blocking timer stays responsive.
        historyWorker.execute {
          try {
            val start = dayStart(now, ZoneId.systemDefault())
            val raw = context.getSystemService(UsageStatsManager::class.java).queryEvents(start - 86_400_000L, now)
            if (raw == null) throw IllegalStateException("Usage history unavailable")
            val events = mutableListOf<AppEvent>()
            val event = UsageEvents.Event()
            while (raw.hasNextEvent()) {
                raw.getNextEvent(event)
                val kind = when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> EventKind.RESUME
                    UsageEvents.Event.ACTIVITY_PAUSED -> EventKind.PAUSE
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> EventKind.SCREEN_OFF
                    UsageEvents.Event.SCREEN_INTERACTIVE -> EventKind.SCREEN_ON
                    UsageEvents.Event.KEYGUARD_SHOWN -> EventKind.LOCK
                    UsageEvents.Event.KEYGUARD_HIDDEN -> EventKind.UNLOCK
                    UsageEvents.Event.DEVICE_SHUTDOWN -> EventKind.SHUTDOWN
                    UsageEvents.Event.DEVICE_STARTUP -> EventKind.STARTUP
                    else -> null
                }
                if (kind != null) events.add(AppEvent(event.timeStamp, kind, event.packageName ?: ""))
            }
            val result = UsageReplay.replay(events, start, now, TARGETS)
            val note = if (!result.hasEvents) "Android returned no history. Earlier usage may be incomplete; live timing continues."
                else if (events.none { it.time < start }) "Today's available history is included. Usage carried over from yesterday may be incomplete."
                else null
            main.post {
                if (hasUsageAccess()) {
                    foreground = result.foreground
                    queryFailed = false
                    historyNote = note
                    // Replace history, rather than add totals: replaying twice cannot count a session twice.
                    if (result.hasEvents) history = Intervals.merge(history.filter { it.end <= start } + result.spans)
                    persist(System.currentTimeMillis())
                } else {
                    queryFailed = true
                    historyNote = "Usage access is off. Protection is inactive."
                }
                finishRefresh()
            }
          } catch (_: RuntimeException) {
            main.post {
                queryFailed = true
                historyNote = "Android usage history is unavailable. Recheck usage access; protection is inactive until it recovers."
                finishRefresh()
            }
          }
        }
    }

    private fun finishRefresh() {
        loading = false
        val callbacks = pendingCallbacks.toList()
        pendingCallbacks.clear()
        callbacks.forEach { it() }
    }

    fun used(now: Long = System.currentTimeMillis()): Long {
        val start = dayStart(now, ZoneId.systemDefault())
        val spans = Intervals.merge(live + Intervals.subtract(history, covered))
        return Intervals.duration(Intervals.clip(spans, start, now))
    }

    fun dashboard(): Dashboard = Dashboard(limit(), used(), installed(), hasUsageAccess(),
        MonitorService.isAlive(), historyNote, MonitorService.problem)
}
