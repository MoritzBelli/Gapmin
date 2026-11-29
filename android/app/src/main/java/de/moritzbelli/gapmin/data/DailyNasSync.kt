package de.moritzbelli.gapmin.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.moritzbelli.gapmin.core.Repo
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Lädt die App-Datenbank einmal am Tag um 8:45 auf den NAS (Einstellung `auto_sync`, Standard an).
 *
 * Jeder Lauf hängt den nächsten für den folgenden Tag 8:45 an (APPEND_OR_REPLACE auf denselben Namen). So bleibt die
 * Uhrzeit auch über Zeitumstellungen fest, anders als bei einem starren 24-h-Intervall. WorkManager ist nicht
 * minutengenau: Im Doze-Modus kann Android den Lauf ins nächste Wartungsfenster schieben, ohne Netz wartet er darauf.
 */
class DailyNasSync(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val db = AppDatabase.get(applicationContext)
        val (url, token, enabled) = db.use {
            Triple(Repo.getSetting(it, "nas_url"), Repo.getSetting(it, "nas_token"), Repo.getSetting(it, "auto_sync") != "0")
        }
        if (enabled && url.isNotBlank()) {
            val r = NasSync.upload(url, token, db.snapshot())
            if (r.ok) {
                db.use { it.exec("INSERT OR REPLACE INTO meta (key, value) VALUES ('last_sync', ?)", listOf((System.currentTimeMillis() / 1000).toString())) }
            } else if (runAttemptCount < MAX_RETRIES) {
                // NAS kurz nicht erreichbar (WLAN gerade weg, Server startet neu): mit Backoff erneut versuchen
                return Result.retry()
            }
        }
        enqueue(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val WORK = "nas-sync-daily"
        private const val MAX_RETRIES = 4
        val AT: LocalTime = LocalTime.of(8, 45)

        /** Beim App-Start aufrufen: plant den Lauf, falls keiner ansteht. Ein bereits geplanter Termin bleibt. */
        fun ensureScheduled(ctx: Context) = enqueue(ctx, ExistingWorkPolicy.KEEP)

        /** Nächster Zeitpunkt 8:45 in der Gerätezeitzone, heute oder morgen. */
        fun nextRun(now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime {
            val today = now.toLocalDate().atTime(AT).atZone(now.zone)
            return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(AT).atZone(now.zone)
        }

        private fun enqueue(ctx: Context, policy: ExistingWorkPolicy) {
            val now = ZonedDateTime.now()
            val delay = Duration.between(now, nextRun(now)).toMillis().coerceAtLeast(0)
            val req = OneTimeWorkRequestBuilder<DailyNasSync>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(WORK, policy, req)
        }
    }
}
