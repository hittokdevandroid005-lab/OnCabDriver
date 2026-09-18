package com.oncab.driver.ui.main

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.karumi.dexter.Dexter
import com.karumi.dexter.PermissionToken
import com.karumi.dexter.listener.PermissionDeniedResponse
import com.karumi.dexter.listener.PermissionGrantedResponse
import com.karumi.dexter.listener.PermissionRequest
import com.karumi.dexter.listener.single.PermissionListener
import com.oncab.driver.Auth.LoginActivity
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityLandingBinding

class LandingActivity : BaseActivity() {

    private lateinit var binding: ActivityLandingBinding
    private var dialogBuilder: AlertDialog.Builder? = null
    private var alertDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLandingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        checkNetworkConnection()

        binding.txtLogin.setOnClickListener {
            val intent = Intent(this@LandingActivity, LoginActivity::class.java)
            intent.putExtra("type", "login")
            startActivity(intent)
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }

        binding.txtReg.setOnClickListener {
            val intent = Intent(this@LandingActivity, LoginActivity::class.java)
            intent.putExtra("type", "register")
            startActivity(intent)
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
    }

    private fun openDexter() {
        Dexter.withContext(applicationContext)
            .withPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            .withListener(object : PermissionListener {
                override fun onPermissionGranted(permissionGrantedResponse: PermissionGrantedResponse) {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    val uri = Uri.fromParts("package", packageName, null)
                    intent.data = uri
                    startActivity(intent)
                }

                override fun onPermissionDenied(permissionDeniedResponse: PermissionDeniedResponse) {
                    Toast.makeText(this@LandingActivity, "Give Permission", Toast.LENGTH_SHORT).show()
                }

                override fun onPermissionRationaleShouldBeShown(permissionRequest: PermissionRequest, permissionToken: PermissionToken) {
                    permissionToken.continuePermissionRequest()
                }
            }).check()
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wifiConnection = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_WIFI)
        val mobileConnection = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_MOBILE)

        return (wifiConnection != null && wifiConnection.isConnected) || (mobileConnection != null && mobileConnection.isConnected)
    }

    private fun checkNetworkConnection() {
        if (!isNetworkAvailable()) {
            startNetWorkDialog(R.layout.network_not_found_layout)
            Toast.makeText(applicationContext, "Please check your internet connection!!!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startNetWorkDialog(layout: Int) {
        registerReceiver(wifiStateChangedReceiver, IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION))

        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        val yesBtn = layoutView.findViewById<AppCompatButton>(R.id.yesBtn)

        dialogBuilder?.setView(layoutView)
        alertDialog = dialogBuilder?.create()
        alertDialog?.setCanceledOnTouchOutside(false)
        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog?.show()

        yesBtn.setOnClickListener {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            alertDialog?.dismiss()
        }
    }



    private val wifiStateChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val extraWifiState = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)

            when (extraWifiState) {
                WifiManager.WIFI_STATE_DISABLED -> Toast.makeText(applicationContext, "WIFI STATE DISABLED", Toast.LENGTH_SHORT).show()
                WifiManager.WIFI_STATE_DISABLING -> Toast.makeText(applicationContext, "WIFI STATE DISABLING", Toast.LENGTH_SHORT).show()
                WifiManager.WIFI_STATE_ENABLED -> Toast.makeText(applicationContext, "WIFI STATE ENABLED", Toast.LENGTH_SHORT).show()
                WifiManager.WIFI_STATE_ENABLING -> Toast.makeText(applicationContext, "WIFI STATE ENABLING", Toast.LENGTH_SHORT).show()
                WifiManager.WIFI_STATE_UNKNOWN -> Toast.makeText(applicationContext, "WIFI STATE UNKNOWN", Toast.LENGTH_SHORT).show()
            }
        }
    }
}



