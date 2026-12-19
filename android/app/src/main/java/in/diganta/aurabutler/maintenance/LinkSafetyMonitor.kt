package `in`.diganta.aurabutler.maintenance

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.MainActivity
import `in`.diganta.aurabutler.R
import androidx.core.app.NotificationCompat.MessagingStyle
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Local-only URL checks for notification text exposed by Android Notification Access. */
object LinkSafetyMonitor {
    private const val PREFS = "aura_maintenance_preferences"
    private const val KEY_ENABLED = "notification_link_monitor_enabled"
    private const val CHANNEL_ID = "aura_link_safety"
    private const val MAX_LINKS_PER_NOTIFICATION = 4
    private const val DEDUP_MS = 45L * 60L * 1_000L
    private val lastWarnings = ConcurrentHashMap<String, Long>()
    private val urlPattern = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>()\\[\\]{}]+").toPattern()

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) createChannel(context)
    }

    fun scanNotification(context: Context, appName: String, notification: Notification) {
        if (!isEnabled(context)) return
        val texts = mutableListOf<String>()
        val extras = notification.extras
        listOf(
            Notification.EXTRA_TITLE,
            Notification.EXTRA_TEXT,
            Notification.EXTRA_BIG_TEXT,
            Notification.EXTRA_SUMMARY_TEXT,
            Notification.EXTRA_SUB_TEXT
        ).forEach { key ->
            extras.getCharSequence(key)?.toString()?.takeIf(String::isNotBlank)?.let(texts::add)
        }
        val style = MessagingStyle.extractMessagingStyleFromNotification(notification)
        style?.messages.orEmpty().takeLast(12).forEach { message ->
            message.text?.toString()?.takeIf(String::isNotBlank)?.let(texts::add)
        }
        inspectText(context, appName, texts.joinToString("\n"))
    }

    fun inspectText(context: Context, source: String, text: String): List<LinkSafetyChecker.Verdict> {
        if (!isEnabled(context) || text.isBlank()) return emptyList()
        val matcher = urlPattern.matcher(text)
        val urls = linkedSetOf<String>()
        while (matcher.find() && urls.size < MAX_LINKS_PER_NOTIFICATION) {
            val candidate = matcher.group().trim().trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}')
            if (candidate.isNotBlank()) urls += candidate
        }
        val results = urls.map(LinkSafetyChecker::check)
        results.filter { it.level == LinkSafetyChecker.Level.HIGH_RISK || it.level == LinkSafetyChecker.Level.CAUTION }
            .forEach { verdict -> postWarning(context, source, verdict) }
        return results
    }

    private fun postWarning(context: Context, source: String, verdict: LinkSafetyChecker.Verdict) {
        val host = verdict.host.ifBlank { "Unknown website" }
        val key = sha256("$source|$host|${verdict.level}")
        val now = System.currentTimeMillis()
        val previous = lastWarnings.put(key, now)
        if (previous != null && now - previous < DEDUP_MS) return
        if (lastWarnings.size > 300) {
            lastWarnings.entries.removeIf { now - it.value > DEDUP_MS }
        }
        createChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            key.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val levelText = if (verdict.level == LinkSafetyChecker.Level.HIGH_RISK) "High-risk link" else "Check this link"
        val reason = verdict.reasons.firstOrNull().orEmpty().take(150)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aura)
            .setContentTitle("$levelText spotted in $source")
            .setContentText("$host — $reason")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$host\n${verdict.reasons.joinToString(" ").take(500)}\nDo not open until you verify the sender and destination."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        
        // Check POST_NOTIFICATIONS permission on Android 13+ before posting
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED
            ) {
                runCatching { NotificationManagerCompat.from(context).notify(key.hashCode(), notification) }
            }
        } else {
            runCatching { NotificationManagerCompat.from(context).notify(key.hashCode(), notification) }
        }
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "AURA link safety alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Local warnings for suspicious URLs found in visible notifications."
                }
            )
        }
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(StandardCharsets.UTF_8))
        .take(12)
        .joinToString("") { "%02x".format(it) }
}
