package com.oncab.driver.ui.main

import android.graphics.Color
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.oncab.driver.R
import com.oncab.driver.Fragment.BusHomeFragment
import com.oncab.driver.Fragment.ShuttleDashboardFragment
import com.oncab.driver.Fragment.TripSummaryFragment
import com.oncab.driver.databinding.ActivityBusBinding

class BusActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBusBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityBusBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(true)
        /*binding.toolbar.title = "SPEED SHUTTLE"*/
        binding.toolbar.setTitleTextColor(Color.WHITE)

        binding.bottomNavigationView.selectedItemId = R.id.shuttle_home

        // Default fragment
        replaceFragment(BusHomeFragment())

        binding.bottomNavigationView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.shuttle_home -> replaceFragment(BusHomeFragment())
                R.id.shuttle_rides -> replaceFragment(ShuttleDashboardFragment())
                R.id.shuttle_menu -> replaceFragment(TripSummaryFragment())
            }
            true
        }

        // inflate menu into toolbar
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
    }

    fun replaceFragment(fragment: Fragment) {
        val ft = supportFragmentManager.beginTransaction()
        ft.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
        ft.replace(R.id.bus_frame_layout, fragment)
        ft.commit()
    }
}
