package com.micmr0.androidcommons.review

import android.app.Activity
import com.google.android.gms.tasks.Task
import com.google.android.play.core.review.ReviewManagerFactory
import java.time.Duration
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex

data class ReviewState(
    val firstUseMillis: Long,
    val lastAttemptMillis: Long? = null,
    val enabled: Boolean = true
)

interface ReviewStore {
    suspend fun readReviewState(): ReviewState?
    suspend fun recordReviewAttempt(timeMillis: Long)
}

data class ReviewPolicy(
    val minimumAge: Duration = Duration.ofDays(3),
    val minimumInterval: Duration = Duration.ofDays(30)
) {
    init {
        require(!minimumAge.isNegative && !minimumInterval.isNegative)
    }

    fun allows(state: ReviewState, now: Long): Boolean =
        state.enabled && now - state.firstUseMillis >= minimumAge.toMillis() &&
            (state.lastAttemptMillis == null || now - state.lastAttemptMillis >= minimumInterval.toMillis())
}

/** Keep one instance per application. Call from the foreground UI on the main thread. */
class InAppReview(
    private val store: ReviewStore,
    private val policy: ReviewPolicy = ReviewPolicy(),
    private val now: () -> Long = System::currentTimeMillis
) {
    private val running = Mutex()

    suspend fun tryReview(activity: Activity, canShow: () -> Boolean) {
        fun ready() = !activity.isFinishing && !activity.isDestroyed &&
            activity.hasWindowFocus() && canShow()

        attempt(::ready) {
            val manager = ReviewManagerFactory.create(activity.applicationContext)
            val info = manager.requestReviewFlow().awaitResult() ?: return@attempt
            if (ready()) manager.launchReviewFlow(activity, info).awaitResult()
        }
    }

    internal suspend fun attempt(canShow: () -> Boolean, request: suspend () -> Unit) {
        if (!running.tryLock()) return
        try {
            if (!canShow()) return
            val state = store.readReviewState() ?: return
            val time = now()
            if (!policy.allows(state, time) || !canShow()) return
            // Play does not report whether it displayed a card. Reserve the attempt before the API call.
            store.recordReviewAttempt(time)
            if (canShow()) request()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Review is optional and must not interrupt the user's action.
        } finally {
            running.unlock()
        }
    }
}

private suspend fun <T> Task<T>.awaitResult(): T? = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        continuation.resume(if (task.isSuccessful) task.result else null)
    }
}
