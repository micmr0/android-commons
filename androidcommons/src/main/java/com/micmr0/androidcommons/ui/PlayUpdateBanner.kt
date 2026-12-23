package com.micmr0.androidcommons.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.android.play.core.appupdate.*
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.*
import com.micmr0.androidcommons.R
import kotlinx.coroutines.delay

/**
 * Flexible Google Play in-app update banner.
 *
 * After the Play confirmation flow returns [Activity.RESULT_OK], the banner
 * switches immediately to a downloading/in-progress state so Update cannot be
 * tapped again while waiting for the first PENDING/DOWNLOADING callback.
 * A non-OK result ([Activity.RESULT_CANCELED] or failure) restores the
 * clickable Update action. [InstallStatus.DOWNLOADED] keeps the Restart action.
 */
@Composable
fun PlayUpdateBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val manager = remember(context) { AppUpdateManagerFactory.create(context) }
    UpdateBanner(manager, modifier)
}

private const val DAY = 86_400_000L

private fun Int.isUpdateInProgress() =
    this == InstallStatus.PENDING || this == InstallStatus.DOWNLOADING || this == InstallStatus.INSTALLING

@Composable
internal fun UpdateBanner(
    manager: AppUpdateManager,
    modifier: Modifier = Modifier,
    now: () -> Long = System::currentTimeMillis
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("play_updates", 0) }
    var info by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var busy by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }

    fun postpone(version: Int) {
        prefs.edit().putInt("version", version).putLong("until", now() + DAY).apply()
        revision++
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            busy = true
            downloading = true
            error = false
            revision++
        } else {
            busy = false
            downloading = false
            error = it.resultCode != Activity.RESULT_CANCELED
            revision++
        }
    }

    LifecycleResumeEffect(manager, revision) {
        var active = true
        val listener = InstallStateUpdatedListener { state ->
            when (state.installStatus()) {
                InstallStatus.PENDING, InstallStatus.DOWNLOADING, InstallStatus.INSTALLING -> {
                    busy = true
                    downloading = true
                    error = false
                }
                InstallStatus.DOWNLOADED, InstallStatus.INSTALLED, InstallStatus.CANCELED, InstallStatus.FAILED -> {
                    busy = false
                    downloading = false
                    error = state.installStatus() == InstallStatus.FAILED
                    revision++
                }
            }
        }
        manager.registerListener(listener)
        manager.appUpdateInfo.addOnCompleteListener { result ->
            if (!active) return@addOnCompleteListener
            val update = if (result.isSuccessful) result.result else null
            info = update
            if (update?.installStatus()?.isUpdateInProgress() == true) {
                busy = true
                downloading = true
                error = false
            }
        }
        onPauseOrDispose {
            active = false
            manager.unregisterListener(listener)
            info = null
        }
    }

    val update = info ?: return
    val status = update.installStatus()
    val ready = status == InstallStatus.DOWNLOADED
    val inProgress = downloading || status.isUpdateInProgress()
    if (!ready && !inProgress && (update.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE ||
        !update.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE))) return
    val version = update.availableVersionCode()
    val remaining = prefs.getLong("until", 0) - now()
    if (!ready && !inProgress && prefs.getInt("version", -1) == version && remaining in 1..DAY) {
        LaunchedEffect(version, revision) {
            delay(remaining)
            revision++
        }
        return
    }
    fun failed() {
        busy = false
        downloading = false
        error = true
        revision++
    }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(when {
                error -> R.string.play_update_failed
                ready -> R.string.play_update_ready
                inProgress -> R.string.play_update_downloading
                else -> R.string.play_update_available
            }), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (inProgress) {
                CircularProgressIndicator(
                    Modifier.padding(horizontal = 12.dp).size(20.dp),
                    strokeWidth = 2.dp
                )
            } else {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    error = false
                    if (ready) {
                        manager.completeUpdate().addOnFailureListener { failed() }
                    } else {
                        val options = AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()
                        if (!manager.startUpdateFlowForResult(update, launcher, options)) failed()
                    }
                }) {
                    Text(stringResource(if (ready) R.string.play_update_restart else R.string.play_update_action))
                }
            }
            IconButton(enabled = !busy && !inProgress, onClick = { postpone(version) }) {
                Icon(Icons.Default.Close, stringResource(R.string.play_update_later))
            }
        }
    }
}
