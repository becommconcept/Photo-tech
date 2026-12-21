package com.becommconcept.phototech.android

import com.becommconcept.phototech.R
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.becommconcept.phototech.model.ReminderFrequency
import java.util.concurrent.TimeUnit

object Reminders {
    private const val CHANNEL_ID = "reminders"
    private const val WORK_NAME = "tidy-reminder"
    private const val NOTIFICATION_ID = 1
    const val EXTRA_OPEN_SORT = "open_sort"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Rappels de rangement", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "Vous rappelle de trier vos nouvelles photos"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun schedule(context: Context, frequency: ReminderFrequency) {
        val wm = WorkManager.getInstance(context)
        if (frequency.days <= 0) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(frequency.days.toLong(), TimeUnit.DAYS)
            .setInitialDelay(frequency.days.toLong(), TimeUnit.DAYS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Mémorise le moment du dernier passage dans l'appli, pour compter les nouvelles photos. */
    fun markOpened(context: Context) {
        prefs(context).edit().putLong("lastOpenedSeconds", System.currentTimeMillis() / 1000).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun notify(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val since = prefs(context).getLong("lastOpenedSeconds", 0)
        val (newPhotos, newScreenshots) = countSince(context, since)
        if (newPhotos == 0) return
        val text = buildString {
            append(if (newPhotos > 1) "$newPhotos nouvelles photos" else "1 nouvelle photo")
            if (newScreenshots > 0) {
                append(" dont ")
                append(if (newScreenshots > 1) "$newScreenshots captures d'écran" else "1 capture d'écran")
            }
            append(" à trier")
        }
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_SORT, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = android.app.Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("C'est l'heure du tri")
            .setContentText(text)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun countSince(context: Context, sinceSeconds: Long): Pair<Int, Int> {
        val uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        var photos = 0
        var screenshots = 0
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.RELATIVE_PATH),
                "${MediaStore.Images.Media.DATE_ADDED} > ?",
                arrayOf(sinceSeconds.toString()),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    photos++
                    val path = c.getString(0)?.lowercase() ?: ""
                    if ("screenshot" in path) screenshots++
                }
            }
        }
        return photos to screenshots
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Reminders.notify(applicationContext)
        return Result.success()
    }
}
