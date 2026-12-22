package com.becommconcept.phototech.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Analyse de la galerie appli fermée : doublons, lieux, objets, textes et visages.
 * Android accorde une dizaine de minutes par passage ; l'analyse reprend là où elle s'est arrêtée
 * grâce aux caches. Le passage régulier n'a lieu que téléphone en charge.
 */
class AnalysisWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!hasPhotoAccess(applicationContext)) return Result.success()
        val controller = (applicationContext as PhotoTechApplication).controller
        val finished = withTimeoutOrNull(RUN_MILLIS) { controller.ensureAnalyzed() } != null
        if (!finished) {
            controller.stopAnalysis()
            // Pas fini : on redemande un passage, qui attendra que les conditions soient réunies.
            scheduleSoon(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "analysis-periodic"
        private const val SOON = "analysis-soon"
        private const val RUN_MILLIS = 9 * 60 * 1000L

        private fun hasPhotoAccess(context: Context): Boolean {
            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_IMAGES
            else Manifest.permission.READ_EXTERNAL_STORAGE
            return context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
        }

        /** Passage toutes les 6 heures, téléphone en charge et batterie correcte. */
        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<AnalysisWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Reprise prochaine d'une analyse inachevée (appli quittée en cours d'analyse), batterie correcte. */
        fun scheduleSoon(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val request = OneTimeWorkRequestBuilder<AnalysisWorker>()
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .setInitialDelay(1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, policy, request)
        }
    }
}
