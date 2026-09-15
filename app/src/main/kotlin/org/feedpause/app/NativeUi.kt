package org.feedpause.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

/** Framework-only UI also used by the offline APK and the accessibility overlay. */
object NativeUi {
    val background = Color.rgb(247, 248, 242)
    val green = Color.rgb(34, 92, 73)
    val ink = Color.rgb(29, 49, 41)
    val muted = Color.rgb(96, 111, 100)
    val lime = Color.rgb(233, 244, 194)
    val line = Color.rgb(224, 230, 218)

    fun dp(c: Context, value: Int) = (value * c.resources.displayMetrics.density).toInt()
    fun shape(color: Int, radius: Float = 24f) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
    }
    fun text(c: Context, label: String, size: Float = 16f, color: Int = ink, bold: Boolean = false) = TextView(c).apply {
        text = label; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setLineSpacing(dp(c, 3).toFloat(), 1f)
    }
    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun LinearLayout.space(height: Int) { addView(View(context), LinearLayout.LayoutParams(1, dp(context, height))) }
    fun LinearLayout.label(value: String, size: Float = 16f, color: Int = ink, bold: Boolean = false): TextView {
        return text(context, value, size, color, bold).also { addView(it) }
    }
    fun button(c: Context, label: String, primary: Boolean = true, click: () -> Unit) = Button(c).apply {
        text = label; isAllCaps = false; textSize = 16f
        setTextColor(if (primary) Color.WHITE else green)
        background = shape(if (primary) green else lime, dp(c, 16).toFloat())
        minHeight = dp(c, 54)
        setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12))
        setOnClickListener { click() }
    }
    fun LinearLayout.action(label: String, primary: Boolean = true, click: () -> Unit) {
        addView(button(context, label, primary, click), LinearLayout.LayoutParams(-1, -2))
    }
    fun insetRoot(c: Context, dark: Boolean = false): LinearLayout = column(c).apply {
        setBackgroundColor(if (dark) green else NativeUi.background)
        setPadding(dp(c, 24), dp(c, 24), dp(c, 24), dp(c, 32))
        setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                view.setPadding(dp(c, 24) + bars.left, dp(c, 24) + bars.top, dp(c, 24) + bars.right, dp(c, 24) + bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(dp(c, 24), dp(c, 24) + insets.systemWindowInsetTop,
                    dp(c, 24), dp(c, 24) + insets.systemWindowInsetBottom)
            }
            insets
        }
    }
    fun duration(ms: Long): String {
        val seconds = ceil(ms.coerceAtLeast(0) / 1000.0).toLong()
        return if (seconds < 3600) "%02d:%02d".format(seconds / 60, seconds % 60)
        else "%dh %02dm".format(seconds / 3600, seconds / 60 % 60)
    }
    fun allowance(minutes: Int) = if (minutes < 60) "$minutes min" else "${minutes / 60}h ${minutes % 60}m"

    fun blockScreen(c: Context, returnHome: () -> Unit): View {
        val content = insetRoot(c, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            label("FEEDPAUSE", 13f, lime, true)
            space(48)
            label("Ⅱ", 76f, lime, true)
            space(32)
            label("You've reached\ntoday's limit", 32f, Color.WHITE, true).gravity = Gravity.CENTER
            space(20)
            label("The feed can wait.\nTake a little time for yourself.", 18f, Color.WHITE).gravity = Gravity.CENTER
            space(36)
            label("TikTok is paused until midnight", 16f, lime, true).gravity = Gravity.CENTER
            space(8)
            label("Access returns at 12:00 AM, ${LocalDate.now().plusDays(1).format(DateTimeFormatter.ofPattern("MMM d"))}, on your phone's local time.", 14f, Color.WHITE).gravity = Gravity.CENTER
            space(36)
            action("Return home", false, returnHome)
            space(28)
            label("A stopping point, chosen by you.", 14f, lime).gravity = Gravity.CENTER
        }
        return ScrollView(c).apply {
            setBackgroundColor(green); isFillViewport = true
            addView(content, FrameLayout.LayoutParams(-1, -1))
        }
    }

    fun openSettings(activity: Activity, accessibility: Boolean) {
        val title = if (accessibility) "Allow TikTok protection" else "Allow usage tracking"
        val explanation = if (accessibility) "FeedPause uses accessibility app-window events to detect when TikTok opens and cover it after your daily limit. It does not read screen text, videos, messages, or passwords. Data stays on this phone.\n\nIn the next screen, select FeedPause and enable its service. You can disable access in Android Settings at any time."
        else "FeedPause uses Android's usage history to calculate time spent in TikTok, including earlier today when available. Only TikTok time intervals are saved on this phone; nothing is uploaded.\n\nSelect FeedPause and allow usage access on the next screen."
        AlertDialog.Builder(activity).setTitle(title).setMessage(explanation)
            .setNegativeButton("Not now", null).setPositiveButton("Continue to settings") { _, _ ->
                try {
                    activity.startActivity(Intent(if (accessibility) Settings.ACTION_ACCESSIBILITY_SETTINGS else Settings.ACTION_USAGE_ACCESS_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(activity, "Open Android Settings and search for ${if (accessibility) "Accessibility" else "Usage access"}.", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    fun editLimit(activity: Activity, repo: UsageRepository, saved: () -> Unit) {
        val state = repo.limit()
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((state.pendingMinutes ?: state.minutes).toString())
            selectAll(); contentDescription = "Daily allowance in minutes, from 1 to 1440"
        }
        val body = column(activity).apply {
            setPadding(dp(activity, 24), dp(activity, 12), dp(activity, 24), 0)
            label(if (state.configured) "Today's ${allowance(state.minutes)} stays fixed. This change takes effect tomorrow." else "Choose your daily TikTok allowance. Once saved, changes start the following day.", 15f)
            space(12); addView(input); label("1–1,440 minutes · Resets at midnight", 13f, muted)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(if (state.configured) "Tomorrow's allowance" else "Today's allowance")
            .setView(body).setNegativeButton("Cancel", null).setPositiveButton("Save allowance", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val minutes = input.text.toString().toIntOrNull()
                if (minutes == null || minutes !in 1..1440) input.error = "Enter a whole number from 1 to 1,440."
                else { repo.chooseLimit(minutes); dialog.dismiss(); saved() }
            }
        }
        dialog.show()
    }

    class Ring(c: Context) : View(c) {
        var progress = 0f
            set(value) { field = value.coerceIn(0f, 1f); invalidate() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        override fun onDraw(canvas: Canvas) {
            val stroke = dp(context, 12).toFloat()
            paint.strokeWidth = stroke
            val bounds = RectF(stroke, stroke, width - stroke, height - stroke)
            paint.color = line; canvas.drawArc(bounds, -90f, 360f, false, paint)
            paint.color = green; canvas.drawArc(bounds, -90f, 360f * progress, false, paint)
        }
    }
}
