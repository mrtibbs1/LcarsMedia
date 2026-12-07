package com.lcars.media

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs on Android's schedule (WorkManager) even when LCARS Media is closed:
 * downloads new podcast episodes and deletes expired ones.
 * Interval and Wi-Fi-only are enforced by WorkManager constraints (see AndroidPlatform).
 */
class PodcastWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val podcasts = (applicationContext as LcarsApp).controller.podcasts
        try {
            podcasts.awaitLoaded()
            podcasts.runScheduled(force = true)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
