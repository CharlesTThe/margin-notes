package app.margin.waiting

import app.margin.brief
import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import app.margin.Margin
import app.margin.core.SaveResult
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit

/**
 * Tries to move waiting notes into Documents/Margin while Margin is closed. Android runs it
 * after 1 minute, then waits twice as long after every failed try, up to 5 hours; it survives a restart of the phone.
 */
class RetryWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val margin = Margin.get(applicationContext)
        val waiting = try {
            // On Margin's own background thread, so it never writes at the same time as a summon.
            margin.io.submit(Callable { margin.saver.flush().filterIsInstance<SaveResult.Waiting>() }).get()
        } catch (e: Exception) {
            Log.w("Margin", "background retry failed: ${e.brief()}")
            return Result.retry()
        }
        Log.i("Margin", "background retry: ${waiting.size} still waiting")
        Notices.waiting(applicationContext, waiting)
        return if (waiting.isEmpty()) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "retry-waiting-notes"

        fun schedule(context: Context) {
            val request = OneTimeWorkRequest.Builder(RetryWorker::class.java)
                .setInitialDelay(1, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            // KEEP: a job that is already waiting to try again stays; one job is enough for every waiting note.
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}

/** After any try outside the background job: show or clear the notification, and keep the job only while notes wait. */
fun reportWaiting(context: Context, waiting: List<SaveResult.Waiting>) {
    // The technical words stay in the log; the notification and home screen say it plainly.
    waiting.forEach { android.util.Log.w("Margin", "still waiting ${it.id}: ${it.detail.substringBefore(':')}") }
    Notices.waiting(context, waiting)
    if (waiting.isEmpty()) RetryWorker.cancel(context) else RetryWorker.schedule(context)
}
