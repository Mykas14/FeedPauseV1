package org.feedpause.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private lateinit var repo: UsageRepository
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = UsageRepository.get(this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Color(NativeUi.green), onPrimary = Color.White,
                background = Color(NativeUi.background), surface = Color.White,
                onSurface = Color(NativeUi.ink), secondaryContainer = Color(NativeUi.lime)
            )) {
                var data by remember { mutableStateOf(repo.dashboard()) }
                LaunchedEffect(Unit) {
                    var count = 0
                    while (true) {
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            if (++count % 15 == 0 && !MonitorService.isAlive()) repo.refreshHistory()
                            data = repo.dashboard()
                        }
                        delay(500)
                    }
                }
                DashboardScreen(data,
                    edit = { NativeUi.editLimit(this, repo) { data = repo.dashboard() } },
                    usage = { NativeUi.openSettings(this, false) },
                    protection = { NativeUi.openSettings(this, true) })
            }
        }
    }
    override fun onResume() { super.onResume(); repo.refreshHistory() }
}

@Composable
private fun DashboardScreen(data: Dashboard, edit: () -> Unit, usage: () -> Unit, protection: () -> Unit) {
    val green = Color(NativeUi.green)
    val muted = Color(NativeUi.muted)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("Ⅱ  FeedPause", color = green, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d")).uppercase(), color = muted, fontSize = 12.sp)
        Text("More life.\nLess endless scrolling.", fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold)
        Text("A daily stopping point for TikTok, chosen by you.", color = muted)
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(14.dp)) {
            Text(when {
                !data.limit.configured -> "Let's choose your first stopping point"
                !data.installed -> "Protection inactive · TikTok not installed"
                !data.active -> "Protection inactive · Finish setup below"
                data.blocked -> "Protection active · TikTok paused until midnight"
                else -> "Protection active · Your daily pause is ready"
            }, Modifier.padding(16.dp), color = green, fontSize = 14.sp)
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("TODAY'S TIKTOK ALLOWANCE", fontSize = 12.sp, color = muted)
                Box(Modifier.size(210.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { (data.usedMs.toFloat() / (data.limit.minutes * 60_000f)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxSize(), color = green, strokeWidth = 12.dp, trackColor = Color(NativeUi.line))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(NativeUi.duration(data.remainingMs), fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (data.blocked) "allowance reached" else "remaining today", fontSize = 13.sp, color = muted)
                    }
                }
                Text("${NativeUi.duration(data.usedMs)} used · ${NativeUi.allowance(data.limit.minutes)} limit", fontWeight = FontWeight.Medium)
                Text("Fresh start every midnight", fontSize = 13.sp, color = muted)
            }
        }
        Text(if (data.installed) "TikTok · Daily limit" else "TikTok isn't installed on this phone", fontWeight = FontWeight.SemiBold)
        Text("The whole TikTok app is timed, including browsing and messages. Lite and browser use aren't covered.", color = muted, fontSize = 14.sp)
        if (data.limit.configured) {
            Text(data.limit.pendingMinutes?.let { "${NativeUi.allowance(it)} scheduled for ${data.limit.pendingDay}" }
                ?: "${NativeUi.allowance(data.limit.minutes)} again tomorrow", fontWeight = FontWeight.Medium)
        }
        Button(onClick = edit, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) {
            Text(if (data.limit.configured) "Change tomorrow's allowance" else "Set today's allowance")
        }
        Text("Once today's allowance is saved, changes take effect tomorrow. There is no in-app override after the limit.", color = muted, fontSize = 13.sp)
        Text("KEEP YOUR PAUSE WORKING", fontSize = 12.sp, color = muted, fontWeight = FontWeight.SemiBold)
        FilledTonalButton(onClick = usage, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
            Text(if (data.usageAllowed) "✓ Usage access enabled · Review" else "1. Enable usage access")
        }
        FilledTonalButton(onClick = protection, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
            Text(if (data.serviceAlive) "✓ Protection connected · Review" else "2. Enable TikTok protection")
        }
        data.serviceProblem?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
        data.historyNote?.let { Text(it, color = muted, fontSize = 14.sp) }
        if (!data.serviceAlive) Text("Select FeedPause in Android Accessibility settings. If Android marks it restricted, check FeedPause's App info for Allow restricted settings.", color = muted, fontSize = 14.sp)
        HorizontalDivider()
        Text("PRIVATE BY DESIGN", color = green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("Your usage stays on this phone. No account, no uploads, and no reading your screen or messages.", color = muted, fontSize = 14.sp)
        Text("You stay in control: Android Settings can disable protection at any time. FeedPause measures app time, not doomscrolling or mental health.", color = muted, fontSize = 13.sp)
    }
}
