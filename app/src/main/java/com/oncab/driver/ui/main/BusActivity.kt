package com.oncab.driver.ui.main

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.oncab.driver.R
import com.oncab.driver.Fragment.BusHomeFragment
import com.oncab.driver.Fragment.ShuttleDashboardFragment
import com.oncab.driver.Fragment.TripDetailsFragment
import com.oncab.driver.Fragment.PreTripCheckFragment
import com.oncab.driver.Fragment.LiveNavigationFragment
import com.oncab.driver.Fragment.TripSummaryFragment
import com.oncab.driver.databinding.ActivityBusBinding

class BusActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBusBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep default status bar to avoid content overlap under the status bar
        // If a full-bleed design is desired later, consider using WindowInsets to apply top padding to fragments.

        binding = ActivityBusBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Default fragment
        replaceFragment(BusHomeFragment())

        binding.bottomNavigationView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.shuttle_home -> replaceFragment(BusHomeFragment())
                R.id.shuttle_rides -> replaceFragment(ShuttleDashboardFragment())
                R.id.shuttle_active -> replaceFragment(TripDetailsFragment())
            /*    R.id.shuttle_earnings -> replaceFragment(PreTripCheckFragment()) // Placeholder for now*/
                R.id.shuttle_profile -> replaceFragment(TripSummaryFragment()) // Placeholder for now
            }
            true
        }
    }

    private fun replaceFragment(fragment: Fragment) {
        val ft = supportFragmentManager.beginTransaction()
        ft.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
        ft.replace(R.id.bus_frame_layout, fragment)
        ft.commit()
    }
}
