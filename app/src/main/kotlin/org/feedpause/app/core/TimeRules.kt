package org.feedpause.app.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Span(val start: Long, val end: Long)

object Intervals {
    fun merge(spans: List<Span>): List<Span> {
        val result = mutableListOf<Span>()
        spans.filter { it.end > it.start }.sortedBy { it.start }.forEach { next ->
            val previous = result.lastOrNull()
            if (previous != null && next.start <= previous.end) {
                result[result.lastIndex] = Span(previous.start, maxOf(previous.end, next.end))
            } else result.add(next)
        }
        return result
    }

    fun clip(spans: List<Span>, start: Long, end: Long) =
        merge(spans.map { Span(maxOf(it.start, start), minOf(it.end, end)) })

    fun subtract(spans: List<Span>, excluded: List<Span>): List<Span> {
        var result = merge(spans)
        merge(excluded).forEach { cut ->
            result = result.flatMap { span ->
                if (cut.end <= span.start || cut.start >= span.end) listOf(span)
                else listOf(Span(span.start, minOf(span.end, cut.start)),
                    Span(maxOf(span.start, cut.end), span.end)).filter { it.end > it.start }
            }
        }
        return result
    }

    fun duration(spans: List<Span>) = merge(spans).sumOf { it.end - it.start }
}

data class LimitState(
    val day: LocalDate,
    val minutes: Int = 30,
    val configured: Boolean = false,
    val pendingMinutes: Int? = null,
    val pendingDay: LocalDate? = null
) {
    fun rollTo(today: LocalDate): LimitState {
        if (today == day) return this
        val apply = pendingDay != null && !today.isBefore(pendingDay)
        return copy(day = today, minutes = if (apply) pendingMinutes ?: minutes else minutes,
            pendingMinutes = if (apply) null else pendingMinutes,
            pendingDay = if (apply) null else pendingDay)
    }

    fun choose(value: Int, today: LocalDate): LimitState {
        require(value in 1..1440) { "Choose 1–1,440 minutes." }
        val current = rollTo(today)
        return if (!current.configured) current.copy(minutes = value, configured = true)
        else current.copy(pendingMinutes = value, pendingDay = today.plusDays(1))
    }

    fun exhausted(usedMs: Long) = configured && usedMs >= minutes * 60_000L
}

fun dayStart(now: Long, zone: ZoneId): Long = Instant.ofEpochMilli(now).atZone(zone)
    .toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

data class ProtectionDecision(val ready: Boolean, val shouldBlock: Boolean, val canCount: Boolean)
fun protectionDecision(
    usageAllowed: Boolean, historyAvailable: Boolean, configured: Boolean,
    interrupted: Boolean, inTarget: Boolean, unlocked: Boolean, exhausted: Boolean
): ProtectionDecision {
    val ready = usageAllowed && historyAvailable && configured && !interrupted
    val eligible = ready && inTarget && unlocked
    return ProtectionDecision(ready, eligible && exhausted, eligible)
}

fun observationSpan(lastWall: Long, now: Long, lastElapsed: Long, elapsed: Long): Span? {
    val wallDelta = now - lastWall
    val elapsedDelta = elapsed - lastElapsed
    return if (wallDelta in 1..5_000 && kotlin.math.abs(wallDelta - elapsedDelta) < 1_000)
        Span(lastWall, now) else null
}

enum class EventKind { RESUME, PAUSE, SCREEN_OFF, SCREEN_ON, LOCK, UNLOCK, SHUTDOWN, STARTUP }
data class AppEvent(val time: Long, val kind: EventKind, val pkg: String = "")
data class Replay(val spans: List<Span>, val foreground: String?, val hasEvents: Boolean)

/** Replays events before midnight to establish carry-in, without inventing missing history. */
object UsageReplay {
    fun replay(events: List<AppEvent>, start: Long, now: Long, targets: Set<String>): Replay {
        var foreground: String? = null
        var interactive = true
        var unlocked = true
        var cursor = events.minOfOrNull { it.time } ?: start
        val spans = mutableListOf<Span>()
        events.filter { it.time <= now }.sortedBy { it.time }.forEach { event ->
            if (foreground in targets && interactive && unlocked) {
                spans.add(Span(maxOf(cursor, start), event.time))
            }
            when (event.kind) {
                EventKind.RESUME -> foreground = event.pkg
                EventKind.PAUSE -> if (foreground == event.pkg) foreground = null
                EventKind.SCREEN_OFF -> interactive = false
                EventKind.SCREEN_ON -> interactive = true
                EventKind.LOCK -> unlocked = false
                EventKind.UNLOCK -> unlocked = true
                EventKind.SHUTDOWN, EventKind.STARTUP -> { foreground = null; interactive = false; unlocked = false }
            }
            cursor = event.time
        }
        if (foreground in targets && interactive && unlocked) spans.add(Span(maxOf(cursor, start), now))
        return Replay(Intervals.clip(spans, start, now),
            foreground.takeIf { interactive && unlocked }, events.isNotEmpty())
    }
}
