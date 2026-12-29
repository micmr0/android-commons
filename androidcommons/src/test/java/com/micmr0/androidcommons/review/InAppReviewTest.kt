package com.micmr0.androidcommons.review

import java.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class InAppReviewTest {
    private val day = Duration.ofDays(1).toMillis()
    private val store = object : ReviewStore {
        var state: ReviewState? = ReviewState(0)
        override suspend fun readReviewState() = state
        override suspend fun recordReviewAttempt(timeMillis: Long) {
            state = state?.copy(lastAttemptMillis = timeMillis)
        }
    }

    @Test fun timingBoundariesAndOptOut() {
        val policy = ReviewPolicy()
        assertFalse(policy.allows(ReviewState(0), 3 * day - 1))
        assertTrue(policy.allows(ReviewState(0), 3 * day))
        assertFalse(policy.allows(ReviewState(0, day), 31 * day - 1))
        assertTrue(policy.allows(ReviewState(0, day), 31 * day))
        assertFalse(policy.allows(ReviewState(0, enabled = false), 90 * day))
        assertFalse(policy.allows(ReviewState(day), 0))
        assertTrue(ReviewPolicy(Duration.ZERO, Duration.ofHours(1)).allows(ReviewState(0, 0), 3600000))
    }

    @Test fun missingStateAndBlockedUiDoNotConsumeAttempt() = runBlocking {
        val review = InAppReview(store, now = { 5 * day })
        store.state = null
        review.attempt({ true }) { fail() }
        store.state = ReviewState(0)
        review.attempt({ false }) { fail() }
        assertNull(store.state?.lastAttemptMillis)
    }

    @Test fun errorsAreSilentAndAttemptsSurviveRecreation() = runBlocking {
        val review = InAppReview(store, now = { 5 * day })
        review.attempt({ true }) {
            review.attempt({ true }) { fail() }
            error("Play unavailable")
        }
        assertEquals(5 * day, store.state?.lastAttemptMillis)
        InAppReview(store, now = { 34 * day }).attempt({ true }) { fail() }
        var called = false
        InAppReview(store, now = { 35 * day }).attempt({ true }) { called = true }
        assertTrue(called)
    }

    @Test fun cancellationIsNotSwallowed() = runBlocking {
        val review = InAppReview(store, now = { 5 * day })
        try {
            review.attempt({ true }) { throw CancellationException() }
            fail()
        } catch (_: CancellationException) {
            assertEquals(5 * day, store.state?.lastAttemptMillis)
        }
    }
}
