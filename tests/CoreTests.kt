import org.feedpause.app.core.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private var passed = 0
private fun test(name: String, block: () -> Unit) {
    try { block(); passed++; println("PASS: $name") }
    catch (error: Throwable) { throw AssertionError("FAIL: $name", error) }
}
private fun <T> eq(expected: T, actual: T) { check(expected == actual) { "Expected $expected, got $actual" } }
private val targets = setOf("tiktok", "trill")
private fun event(t: Long, kind: EventKind, pkg: String = "") = AppEvent(t, kind, pkg)
private fun usage(vararg events: AppEvent, start: Long = 0, now: Long = 100) =
    UsageReplay.replay(events.toList(), start, now, targets).spans.let(Intervals::duration)

fun main() {
    val today = LocalDate.of(2026, 9, 14)
    test("Initial allowance applies immediately") { eq(1, LimitState(today).choose(1, today).minutes) }
    test("Maximum allowance accepted") { eq(1440, LimitState(today).choose(1440, today).minutes) }
    test("Zero allowance rejected") { check(runCatching { LimitState(today).choose(0, today) }.isFailure) }
    test("Negative allowance rejected") { check(runCatching { LimitState(today).choose(-1, today) }.isFailure) }
    test("Over maximum rejected") { check(runCatching { LimitState(today).choose(1441, today) }.isFailure) }
    test("Exhaustion is inclusive at exact limit") { check(LimitState(today).choose(1, today).exhausted(60_000)) }
    test("No early block") { check(!LimitState(today).choose(1, today).exhausted(59_999)) }
    test("Unconfigured user is never blocked") { check(!LimitState(today).exhausted(999_999_999)) }
    val chosen = LimitState(today).choose(30, today)
    val scheduled = chosen.choose(60, today)
    test("Increasing limit cannot bypass today's block") { eq(30, scheduled.minutes); check(scheduled.exhausted(1_800_000)) }
    test("Lower limit also starts tomorrow") { eq(30, chosen.choose(1, today).minutes) }
    test("Pending allowance applies at midnight") { eq(60, scheduled.rollTo(today.plusDays(1)).minutes) }
    test("Pending allowance applies after days away") { eq(60, scheduled.rollTo(today.plusDays(5)).minutes) }
    test("Applied pending allowance is cleared") { eq(null, scheduled.rollTo(today.plusDays(1)).pendingMinutes) }
    test("Unchanged allowance carries to next day") { eq(30, chosen.rollTo(today.plusDays(1)).minutes) }
    test("Latest scheduled change wins") { eq(15, scheduled.choose(15, today).rollTo(today.plusDays(1)).minutes) }
    test("Backward date does not apply tomorrow's allowance") { eq(30, scheduled.rollTo(today.minusDays(1)).minutes) }
    test("Foreground interval") { eq(50L, usage(event(10, EventKind.RESUME, "tiktok"), event(60, EventKind.PAUSE, "tiktok"))) }
    test("Switching apps stops time without a pause event") { eq(20L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.RESUME, "other"))) }
    test("Repeated resume does not duplicate time") { eq(90L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.RESUME, "tiktok"))) }
    test("Unrelated pause does not end TikTok") { eq(90L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.PAUSE, "other"))) }
    test("Screen off stops time") { eq(20L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.SCREEN_OFF))) }
    test("Lock stops time even while display stays on") { eq(20L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.LOCK))) }
    test("Screen on while locked does not count") { eq(20L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.LOCK), event(40, EventKind.SCREEN_OFF), event(60, EventKind.SCREEN_ON))) }
    test("Unlock resumes remaining foreground app") { eq(60L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.LOCK), event(60, EventKind.UNLOCK))) }
    test("Shutdown ends previous session") { eq(20L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.SHUTDOWN))) }
    test("Unexpected restart does not bridge downtime") { eq(20L, usage(event(10, EventKind.RESUME, "tiktok"), event(30, EventKind.STARTUP), event(60, EventKind.SCREEN_ON), event(70, EventKind.UNLOCK))) }
    test("Session crossing midnight is clipped") { eq(50L, usage(event(-20, EventKind.RESUME, "tiktok"), event(50, EventKind.PAUSE, "tiktok"))) }
    test("Missing resume does not invent earlier usage") { eq(0L, usage(event(50, EventKind.PAUSE, "tiktok"))) }
    test("Empty history is distinguishable from observed zero") { check(!UsageReplay.replay(emptyList(), 0, 100, targets).hasEvents) }
    test("Both standard TikTok packages count") { eq(80L, usage(event(20, EventKind.RESUME, "trill"))) }
    test("Other apps and Lite are excluded") { eq(0L, usage(event(20, EventKind.RESUME, "tiktok.lite"))) }
    test("Out of order events are sorted") { eq(40L, usage(event(60, EventKind.PAUSE, "tiktok"), event(20, EventKind.RESUME, "tiktok"))) }
    test("Future events are excluded") { eq(80L, usage(event(20, EventKind.RESUME, "tiktok"), event(200, EventKind.PAUSE, "tiktok"))) }
    test("Replaying history and live spans cannot double count") { eq(100L, Intervals.duration(listOf(Span(0, 60), Span(30, 100), Span(0, 60)))) }
    test("Blocking overlay time is excluded") { eq(40L, Intervals.duration(Intervals.subtract(listOf(Span(0, 100)), listOf(Span(40, 100))))) }
    test("Live background observation overrides lagged history") {
        val corrected = Intervals.subtract(listOf(Span(0, 100)), listOf(Span(20, 100))) + Span(20, 40)
        eq(40L, Intervals.duration(corrected))
    }
    test("Exclusions can split intervals") { eq(listOf(Span(0, 20), Span(40, 100)), Intervals.subtract(listOf(Span(0, 100)), listOf(Span(20, 40)))) }
    test("Touching exclusions do not remove extra time") { eq(listOf(Span(0, 20)), Intervals.subtract(listOf(Span(0, 20)), listOf(Span(20, 40)))) }
    test("Multiple overlapping exclusions merge") { eq(40L, Intervals.duration(Intervals.subtract(listOf(Span(0, 100)), listOf(Span(20, 50), Span(40, 80))))) }
    test("Midnight resets used duration") { eq(0L, Intervals.duration(Intervals.clip(listOf(Span(0, 100)), 100, 200))) }
    test("Invalid spans ignored") { eq(emptyList<Span>(), Intervals.merge(listOf(Span(10, 5), Span(0, 0)))) }
    test("Local midnight uses device timezone") {
        eq(Instant.parse("2026-09-13T16:00:00Z").toEpochMilli(), dayStart(Instant.parse("2026-09-14T10:00:00Z").toEpochMilli(), ZoneId.of("Asia/Manila")))
    }
    test("Daylight saving day boundaries") {
        val zone = ZoneId.of("America/New_York")
        val a = dayStart(Instant.parse("2026-03-08T16:00:00Z").toEpochMilli(), zone)
        val b = dayStart(Instant.parse("2026-03-09T16:00:00Z").toEpochMilli(), zone)
        eq(23 * 3_600_000L, b - a)
    }
    fun decision(permission: Boolean = true, history: Boolean = true, configured: Boolean = true,
        interrupted: Boolean = false, target: Boolean = true, unlocked: Boolean = true, exhausted: Boolean = true) =
        protectionDecision(permission, history, configured, interrupted, target, unlocked, exhausted)
    test("Opening exhausted TikTok requests the block") { check(decision().shouldBlock) }
    test("Every reopening requests the block again") { check(!decision(target = false).shouldBlock); check(decision().shouldBlock) }
    test("Permission removal removes block and stops observation") { eq(ProtectionDecision(false, false, false), decision(permission = false)) }
    test("Permission restoration reinstates exhausted block") { check(decision(permission = true).shouldBlock) }
    test("Unavailable history marks monitoring inactive") { check(!decision(history = false).ready) }
    test("Empty available history can still use live monitoring") { check(decision(history = true, exhausted = false).canCount) }
    test("Unconfigured allowance never blocks") { check(!decision(configured = false).shouldBlock) }
    test("Interrupted service stops protection") { eq(ProtectionDecision(false, false, false), decision(interrupted = true)) }
    test("Leaving TikTok removes block and stops count") { eq(ProtectionDecision(true, false, false), decision(target = false)) }
    test("Screen lock removes block and stops count") { eq(ProtectionDecision(true, false, false), decision(unlocked = false)) }
    test("New day's unused allowance releases block") { eq(ProtectionDecision(true, false, true), decision(exhausted = false)) }
    test("Ordinary monotonic sample is recorded") { eq(Span(1000, 1500), observationSpan(1000, 1500, 500, 1000)) }
    test("Backward wall clock does not produce negative usage") { eq(null, observationSpan(1000, 500, 500, 1000)) }
    test("Forward wall clock jump does not invent usage") { eq(null, observationSpan(1000, 86_401_000, 500, 1000)) }
    test("Mismatched wall and elapsed clocks are rejected") { eq(null, observationSpan(1000, 4500, 500, 1000)) }
    test("Long process suspension defers to system history") { eq(null, observationSpan(1000, 11000, 500, 10500)) }
    println("\n$passed core tests passed.")
}
