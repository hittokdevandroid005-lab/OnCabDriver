package com.oncab.driver.Classes

import android.app.Activity
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.material.snackbar.Snackbar
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

class AppUpdateHelper(private val activity: Activity) {

    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(activity)
    private val TAG = "AppUpdateHelper"

    private val installStateUpdatedListener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) {
            showUpdateDownloadedSnackbar()
        }
    }

    fun checkForUpdate(
        updateLauncher: ActivityResultLauncher<IntentSenderRequest>,
        forceUpdate: Boolean = false,
        onNoUpdate: (() -> Unit)? = null
    ) {
        try {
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
                        Log.w(TAG, "Error starting update flow: ${e.message}")
                        onNoUpdate?.invoke()
                    }
                } else {
                    onNoUpdate?.invoke()
                }
            }.addOnFailureListener { e ->
                // Catch ERROR_APP_NOT_OWNED (-10) for development/sideloaded builds
                val msg = e.message ?: ""
                if (msg.contains("-10") || msg.contains("NOT_OWNED") || msg.contains("not owned")) {
                    Log.d(TAG, "Development/sideloaded build detected (not installed via Play Store). Skipping update check.")
                } else {
                    Log.w(TAG, "In-app update check failed: $msg")
                }
                onNoUpdate?.invoke()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Exception during app update check: ${e.message}")
            onNoUpdate?.invoke()
        }
    }

    fun onResumeCheck(updateLauncher: ActivityResultLauncher<IntentSenderRequest>) {
        try {
            appUpdateManager.appUpdateInfo.addOnSuccessListener { appUpdateInfo ->
                if (appUpdateInfo.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        updateLauncher,
                        AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                    )
                } else if (appUpdateInfo.installStatus() == InstallStatus.DOWNLOADED) {
                    showUpdateDownloadedSnackbar()
                }
            }.addOnFailureListener {
                // Silently ignore for development builds
            }
        } catch (_: Exception) {}
    }

    fun unregisterListener() {
        try {
            appUpdateManager.unregisterListener(installStateUpdatedListener)
        } catch (_: Exception) {}
    }

    private fun showUpdateDownloadedSnackbar() {
        try {
            val rootView = activity.findViewById<android.view.View>(android.R.id.content) ?: return
            Snackbar.make(
                rootView,
                "An update has just been downloaded.",
                Snackbar.LENGTH_INDEFINITE
            ).apply {
                setAction("RESTART") { appUpdateManager.completeUpdate() }
                show()
            }
        } catch (_: Exception) {}
    }
}
