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

@Composable
fun PlayUpdateBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val manager = remember(context) { AppUpdateManagerFactory.create(context) }
    UpdateBanner(manager, modifier)
}

private const val DAY = 86_400_000L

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
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }

    fun postpone(version: Int) {
        prefs.edit().putInt("version", version).putLong("until", now() + DAY).apply()
        revision++
    }

    var launchedVersion by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        busy = false
        if (it.resultCode == Activity.RESULT_CANCELED) postpone(launchedVersion)
        else {
            error = it.resultCode != Activity.RESULT_OK
            revision++
        }
    }

    LifecycleResumeEffect(manager, revision) {
        var active = true
        val listener = InstallStateUpdatedListener { state ->
            when (state.installStatus()) {
                InstallStatus.DOWNLOADED, InstallStatus.INSTALLED, InstallStatus.CANCELED, InstallStatus.FAILED -> {
                    busy = false
                    error = state.installStatus() == InstallStatus.FAILED
                    revision++
                }
            }
        }
        manager.registerListener(listener)
        manager.appUpdateInfo.addOnCompleteListener { result ->
            if (active) info = if (result.isSuccessful) result.result else null
        }
        onPauseOrDispose {
            active = false
            manager.unregisterListener(listener)
            info = null
        }
    }

    val update = info ?: return
    val ready = update.installStatus() == InstallStatus.DOWNLOADED
    if (!ready && (update.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE ||
        !update.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) ||
        update.installStatus() in listOf(InstallStatus.PENDING, InstallStatus.DOWNLOADING, InstallStatus.INSTALLING))) return
    val version = update.availableVersionCode()
    val remaining = prefs.getLong("until", 0) - now()
    if (prefs.getInt("version", -1) == version && remaining in 1..DAY) {
        LaunchedEffect(version, revision) {
            delay(remaining)
            revision++
        }
        return
    }
    fun failed() {
        busy = false
        error = true
        revision++
    }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(when {
                error -> R.string.play_update_failed
                ready -> R.string.play_update_ready
                else -> R.string.play_update_available
            }), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(enabled = !busy, onClick = {
                busy = true
                error = false
                if (ready) {
                    manager.completeUpdate().addOnFailureListener { failed() }
                } else {
                    launchedVersion = version
                    val options = AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()
                    if (!manager.startUpdateFlowForResult(update, launcher, options)) failed()
                }
            }) {
                Text(stringResource(if (ready) R.string.play_update_restart else R.string.play_update_action))
            }
            IconButton(enabled = !busy, onClick = { postpone(version) }) {
                Icon(Icons.Default.Close, stringResource(R.string.play_update_later))
            }
        }
    }
}
