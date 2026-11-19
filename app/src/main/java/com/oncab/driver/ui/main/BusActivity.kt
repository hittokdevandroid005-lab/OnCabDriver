package com.oncab.driver.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.oncab.driver.Classes.AppUpdateHelper
import com.oncab.driver.R
import com.oncab.driver.Fragment.BusHomeFragment
import com.oncab.driver.Fragment.ShuttleDashboardFragment
import com.oncab.driver.Fragment.TripSummaryFragment
import com.oncab.driver.databinding.ActivityBusBinding

class BusActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBusBinding
    private var lastTabClickTime = 0L
    private val TAB_CLICK_THROTTLE_MS = 300L

    private lateinit var appUpdateHelper: AppUpdateHelper

    private val updateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            finishAffinity()
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fine = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarse = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        if (!fine && !coarse) {
            Toast.makeText(this, "Location permission is required for live shuttle tracking", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityBusBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(true)
        binding.toolbar.setTitleTextColor(Color.WHITE)

        checkAndRequestLocationPermissions()

        appUpdateHelper = AppUpdateHelper(this)
        appUpdateHelper.checkForUpdate(updateLauncher, forceUpdate = true)

        binding.bottomNavigationView.selectedItemId = R.id.shuttle_home

        if (savedInstanceState == null) {
            replaceFragment(BusHomeFragment(), addToBackStack = false)
        }

        binding.bottomNavigationView.setOnItemSelectedListener { item ->
            val now = System.currentTimeMillis()
            if (now - lastTabClickTime < TAB_CLICK_THROTTLE_MS) return@setOnItemSelectedListener false
            lastTabClickTime = now

            val currentFragment = supportFragmentManager.findFragmentById(R.id.bus_frame_layout)

            when (item.itemId) {
                R.id.shuttle_home -> {
                    if (currentFragment !is BusHomeFragment) {
                        supportFragmentManager.popBackStack(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
                        replaceFragment(BusHomeFragment(), addToBackStack = false)
                    }
                }
                R.id.shuttle_rides -> {
                    if (currentFragment !is ShuttleDashboardFragment) {
                        supportFragmentManager.popBackStack(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
                        replaceFragment(ShuttleDashboardFragment(), addToBackStack = false)
                    }
                }
                R.id.shuttle_menu -> {
                    if (currentFragment !is TripSummaryFragment) {
                        supportFragmentManager.popBackStack(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
                        replaceFragment(TripSummaryFragment(), addToBackStack = false)
                    }
                }
            }
            true
        }

        binding.toolbar.inflateMenu(R.menu.bus_menu)
        binding.toolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_settings -> {
                    replaceFragment(com.oncab.driver.Fragment.SettingsFragment())
                    true
                }
                else -> false
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBusBackPressed()
            }
        })
    }

    private fun checkAndRequestLocationPermissions() {
        val fineGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            val permissions = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            locationPermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    fun replaceFragment(fragment: Fragment, addToBackStack: Boolean = true) {
        val fragmentManager = supportFragmentManager
        val fragmentTransaction = fragmentManager.beginTransaction()

        fragmentTransaction.setCustomAnimations(
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )

        fragmentTransaction.replace(R.id.bus_frame_layout, fragment)

        if (addToBackStack && fragment !is BusHomeFragment && fragment !is ShuttleDashboardFragment && fragment !is TripSummaryFragment) {
            fragmentTransaction.addToBackStack(fragment.javaClass.simpleName)
        }

        fragmentTransaction.commit()
    }

    private fun handleBusBackPressed() {
        val fragmentManager = supportFragmentManager
        val currentFragment = fragmentManager.findFragmentById(R.id.bus_frame_layout)

        if (fragmentManager.backStackEntryCount > 0) {
            fragmentManager.popBackStack()
            updateBottomNavSelection()
        } else if (currentFragment !is BusHomeFragment) {
            binding.bottomNavigationView.selectedItemId = R.id.shuttle_home
            replaceFragment(BusHomeFragment(), addToBackStack = false)
        } else {
            showExitDialog()
        }
    }

    private fun updateBottomNavSelection() {
        binding.root.post {
            val currentFragment = supportFragmentManager.findFragmentById(R.id.bus_frame_layout)
            when (currentFragment) {
                is BusHomeFragment -> binding.bottomNavigationView.selectedItemId = R.id.shuttle_home
                is ShuttleDashboardFragment -> binding.bottomNavigationView.selectedItemId = R.id.shuttle_rides
                is TripSummaryFragment -> binding.bottomNavigationView.selectedItemId = R.id.shuttle_menu
            }
        }
    }

    private fun showExitDialog() {
        android.app.AlertDialog.Builder(this).apply {
            setTitle("Exit App")
            setMessage("Are you sure you want to exit?")
            setPositiveButton("Yes") { _, _ ->
                finishAffinity()
            }
            setNegativeButton("No", null)
            show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appUpdateHelper.isInitialized) {
            appUpdateHelper.onResumeCheck(updateLauncher)
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::appUpdateHelper.isInitialized) {
            appUpdateHelper.unregisterListener()
        }
    }
}
