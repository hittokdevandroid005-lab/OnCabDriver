package com.oncab.driver.ui.main

import android.graphics.Color
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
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
            android.util.Log.e("UPDATE", "Update flow failed! Result code: " + result.resultCode)
            // If mandatory update is cancelled on BusActivity, exit app
            finishAffinity()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityBusBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(true)
        binding.toolbar.setTitleTextColor(Color.WHITE)

        // Initialize and check Force Auto-Update for Shuttle Bus drivers
        appUpdateHelper = AppUpdateHelper(this)
        appUpdateHelper.checkForUpdate(updateLauncher, forceUpdate = true)

        binding.bottomNavigationView.selectedItemId = R.id.shuttle_home

        // Default fragment on launch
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

        // Inflate menu into toolbar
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

        // Modern back navigation
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBusBackPressed()
            }
        })
    }

    fun replaceFragment(fragment: Fragment, addToBackStack: Boolean = true) {
        val fragmentManager = supportFragmentManager
        val fragmentTransaction = fragmentManager.beginTransaction()

        fragmentTransaction.setCustomAnimations(
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )

        fragmentTransaction.replace(R.id.bus_frame_layout, fragment)

        // Only add sub-navigation/detail fragments to backstack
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
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::appUpdateHelper.isInitialized) {
            appUpdateHelper.unregisterListener()
        }
    }
}
