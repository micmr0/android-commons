# android-commons

Shared Android library used by multiple micmr0 applications. It provides common Compose UI, settings, ads helpers, and Google Play in-app update handling.

## Status

**Status:** Active  
**Publishing:** Git tags such as `v1.7.2`

## PlayUpdateBanner

`PlayUpdateBanner()` shows a flexible Google Play update banner when Play reports an available update.

Banner states:

- **Update available:** “A new version is available” with a clickable **Update** action. Dismissing the banner postpones that version for 24 hours.
- **Downloading / in progress:** After `startUpdateFlowForResult` returns `RESULT_OK`, the banner switches immediately to “Downloading update…” with a progress indicator. The Update action stays unavailable while waiting for the first `PENDING`, `DOWNLOADING`, or `INSTALLING` callback, and throughout those statuses.
- **Canceled or failed flow:** A non-OK Play result (`CANCELED` or `FAILED`) leaves the in-progress state and restores the clickable **Update** action. A failed result also shows the failure message.
- **Update ready:** `DOWNLOADED` shows “Update ready” with **Restart**, which calls `completeUpdate()`.
- **Install finished or canceled:** `INSTALLED`, listener `CANCELED`, and listener `FAILED` leave the in-progress state. A failed install shows the failure message so the user can retry.

The banner is used by Weather Now, ToDoList, and GGPing.

## Google Play In-App Review (planned for v1.7.4)

The library includes `com.google.android.play:review-ktx:2.0.2`. Import
`com.micmr0.androidcommons.review.*`. Implement ReviewStore in your app's
DataStore repository. Persist the first-use timestamp once at initialization.
Return null when not initialized or temporarily deferred. Keep any existing
opt-out and previous prompt timestamp on upgrade. Use epoch milliseconds.

```kotlin
override suspend fun readReviewState(): ReviewState? {
    val prefs = dataStore.data.first()
    return ReviewState(
        firstUseMillis = prefs[firstUse] ?: return null,
        lastAttemptMillis = prefs[lastAttempt],
        enabled = prefs[reviewEnabled] != false
    )
}

override suspend fun recordReviewAttempt(timeMillis: Long) {
    dataStore.edit { it[lastAttempt] = timeMillis }
}
```

Keep one InAppReview instance per app (e.g. in a singleton or shared
ViewModel), not one per recomposition. Configure java.time.Duration values
as needed. Call only on a meaningful success event, on the main thread:

```kotlin
val review = InAppReview(settings, ReviewPolicy(
    minimumAge = Duration.ofDays(3),
    minimumInterval = Duration.ofDays(30)
))
// In a resumed Activity, once per eligible success, not on every state update:
lifecycleScope.launch {
    review.tryReview(this@MainActivity) {
        lifecycle.currentState == Lifecycle.State.RESUMED && !isDialogOpen
    }
}
```

The callback must read current UI state. The helper checks window focus,
prevents overlapping attempts and persists the timestamp before requesting
Play. A failed request or suppressed card still counts as an attempt.
API errors are silent; coroutine cancellation propagates. No rating result
is available. Do not pre-screen users or use this API for a manual rating
button. Keep the Play listing link for that action. Test with a Play-installed
internal testing build and an eligible account; the card is not guaranteed.
