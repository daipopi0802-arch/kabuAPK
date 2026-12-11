package com.kabu.stocktracker.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kabu.stocktracker.MainActivity
import com.kabu.stocktracker.R
import com.kabu.stocktracker.data.local.FileUserDataStorage
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.remote.YahooFinanceClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object AlertNotificationHelper {
    const val CHANNEL_ID = "stockpulse_price_alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "株価アラート通知",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "目標株価や急変動条件を満たしたときに通知します"
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postAlertNotification(context: Context, triggered: TriggeredAlert) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            triggered.alert.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("株価アラート: ${triggered.alert.symbol}")
            .setContentText(triggered.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(triggered.message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(triggered.alert.id.hashCode(), notification)
    }
}

class PriceAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val storage = FileUserDataStorage(applicationContext.filesDir)
        val userData = storage.load()
        if (!userData.settings.backgroundAlertsEnabled) return Result.success()

        val activeAlerts = userData.alerts.filter { it.enabled }
        if (activeAlerts.isEmpty()) return Result.success()

        val okHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val yahoo = YahooFinanceClient(okHttp)

        val symbols = activeAlerts.map { it.symbol }.distinct()
        val quoteMap = coroutineScope {
            symbols.map { symbol ->
                async {
                    runCatching { yahoo.fetchChart(symbol, ChartRange.ONE_DAY).quote }.getOrNull()
                }
            }.awaitAll().filterNotNull().associateBy { it.symbol }
        }

        val now = System.currentTimeMillis()
        val triggeredList = PriceAlertEvaluator.evaluate(activeAlerts, quoteMap, now)
        if (triggeredList.isNotEmpty()) {
            triggeredList.forEach { AlertNotificationHelper.postAlertNotification(applicationContext, it) }
            val triggeredIds = triggeredList.map { it.alert.id }.toSet()
            val updatedAlerts = userData.alerts.map { alert ->
                if (alert.id in triggeredIds) alert.copy(lastTriggeredEpochMs = now) else alert
            }
            storage.save(userData.copy(alerts = updatedAlerts))
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "stockpulse_periodic_alerts"

        fun schedulePeriodic(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<PriceAlertWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }

        fun runImmediateCheck(context: Context) {
            val req = OneTimeWorkRequestBuilder<PriceAlertWorker>().build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }
}
