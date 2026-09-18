package com.oncab.driver.Classes

import android.app.Activity
import android.content.Intent
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.material.snackbar.Snackbar
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.oncab.driver.R

class AppUpdateHelper(private val activity: Activity) {

    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(activity)
    private val TAG = "AppUpdateHelper"

    // Listener to track flexible update progress and completion
    private val installStateUpdatedListener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) {
            // After the update is downloaded, show a notification
            // and request user confirmation to restart the app.
            showUpdateDownloadedSnackbar()
        }
    }

    /**
     * Checks for an update and starts the update flow if available.
     * @param updateLauncher Launcher registered in the Activity to handle the result
     * @param forceUpdate If true, use IMMEDIATE flow. If false, use FLEXIBLE flow.
     * @param onNoUpdate Optional callback when no update is available or cannot be started.
     */
    fun checkForUpdate(
        updateLauncher: ActivityResultLauncher<IntentSenderRequest>,
        forceUpdate: Boolean = false,
        onNoUpdate: (() -> Unit)? = null
    ) {
        val appUpdateInfoTask = appUpdateManager.appUpdateInfo

        appUpdateInfoTask.addOnSuccessListener { appUpdateInfo ->
            val updateType = if (forceUpdate) AppUpdateType.IMMEDIATE else AppUpdateType.FLEXIBLE

            if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                appUpdateInfo.isUpdateTypeAllowed(updateType)
            ) {
                try {
                    if (updateType == AppUpdateType.FLEXIBLE) {
                        appUpdateManager.registerListener(installStateUpdatedListener)
                    }

                    appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        updateLauncher,
                        AppUpdateOptions.newBuilder(updateType).build()
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Error starting update flow: ${e.message}")
                    onNoUpdate?.invoke()
                }
            } else {
                Log.d(TAG, "No update available or type not allowed")
                onNoUpdate?.invoke()
            }
        }.addOnFailureListener {
            Log.e(TAG, "Failed to get app update info: ${it.message}")
            onNoUpdate?.invoke()
        }
    }

    /**
     * Should be called in onResume to handle stalled updates
     */
    fun onResumeCheck(updateLauncher: ActivityResultLauncher<IntentSenderRequest>) {
        appUpdateManager.appUpdateInfo.addOnSuccessListener { appUpdateInfo ->
            if (appUpdateInfo.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                // Resume an immediate update
                appUpdateManager.startUpdateFlowForResult(
                    appUpdateInfo,
                    updateLauncher,
                    AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                )
            } else if (appUpdateInfo.installStatus() == InstallStatus.DOWNLOADED) {
                // Flexible update is already downloaded
                showUpdateDownloadedSnackbar()
            }
        }
    }

    /**
     * Unregister listener to prevent memory leaks
     */
    fun unregisterListener() {
        try {
            appUpdateManager.unregisterListener(installStateUpdatedListener)
        } catch (e: Exception) {
            // Ignore
        }
    }

    private fun showUpdateDownloadedSnackbar() {
        val rootView = activity.findViewById<android.view.View>(android.R.id.content)
        Snackbar.make(
            rootView,
            "An update has just been downloaded.",
            Snackbar.LENGTH_INDEFINITE
        ).apply {
            setAction("RESTART") { appUpdateManager.completeUpdate() }
            show()
        }
    }
}
