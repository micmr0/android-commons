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
