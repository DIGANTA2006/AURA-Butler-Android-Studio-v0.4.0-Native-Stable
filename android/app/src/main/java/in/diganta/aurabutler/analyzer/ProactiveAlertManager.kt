package `in`.diganta.aurabutler.analyzer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import `in`.diganta.aurabutler.MainActivity
import `in`.diganta.aurabutler.model.ButlerSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ProactiveAlertManager {
    private const val CHANNEL_ID_IMPORTANT = "aura_important_analyzer"
    private const val CHANNEL_NAME_IMPORTANT = "AURA important notifications"
    private const val CHANNEL_ID_CRITICAL = "aura_critical_analyzer"
    private const val CHANNEL_NAME_CRITICAL = "AURA critical alerts"

    private fun channelIdFor(item: CapturedNotification): String =
        if (item.priority == NotificationPriority.CRITICAL) CHANNEL_ID_CRITICAL else CHANNEL_ID_IMPORTANT

    private fun channelNameFor(item: CapturedNotification): String =
        if (item.priority == NotificationPriority.CRITICAL) CHANNEL_NAME_CRITICAL else CHANNEL_NAME_IMPORTANT

    private fun importanceFor(item: CapturedNotification): Int =
        if (item.priority == NotificationPriority.CRITICAL) NotificationManager.IMPORTANCE_HIGH
        else NotificationManager.IMPORTANCE_DEFAULT

    /** Creates both important and critical channels at app startup. */
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID_IMPORTANT,
                CHANNEL_NAME_IMPORTANT,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Private alerts for locally classified important notifications"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID_CRITICAL,
                CHANNEL_NAME_CRITICAL,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Private alerts for locally classified critical notifications"
            }
        )
    }

    private fun createChannel(context: Context, item: CapturedNotification) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                channelIdFor(item),
                channelNameFor(item),
                importanceFor(item)
            ).apply {
                description = "Private alerts for locally classified ${item.priority.name.lowercase()} notifications"
            }
        )
    }

    suspend fun maybeAlert(
        context: Context,
        item: CapturedNotification,
        settings: ButlerSettings
    ) = withContext(Dispatchers.IO) {
        if (!settings.proactiveAnalyzerAlerts) return@withContext
        if (item.priority.weight < NotificationPriority.IMPORTANT.weight) return@withContext

        createChannel(context, item)
        val openIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("aura_open_analyzer", true)
        val pending = PendingIntent.getActivity(
            context,
            7001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = when (item.priority) {
            NotificationPriority.CRITICAL ->
                "Critical notification from ${item.appName}. Open AURA for the private details."

            else ->
                "Important notification from ${item.appName}. Open AURA for the private summary."
        }

        val notification = NotificationCompat.Builder(context, channelIdFor(item))
            .setSmallIcon(`in`.diganta.aurabutler.R.drawable.ic_aura)
            .setContentTitle("AURA found something important")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(importanceFor(item).toCompatPriority())
            .build()

        context.getSystemService(NotificationManager::class.java)
            .notify((item.id.hashCode() and 0x7fffffff).coerceAtLeast(1), notification)
    }

    private fun Int.toCompatPriority(): Int = when (this) {
        NotificationManager.IMPORTANCE_HIGH -> NotificationCompat.PRIORITY_HIGH
        NotificationManager.IMPORTANCE_DEFAULT -> NotificationCompat.PRIORITY_DEFAULT
        else -> NotificationCompat.PRIORITY_DEFAULT
    }
}
