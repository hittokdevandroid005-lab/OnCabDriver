package com.oncab.driver.ui.main

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.Auth.BusLoginActivity
import com.oncab.driver.databinding.ActivityAppModeSelectionBinding

class AppModeSelectionActivity : BaseActivity() {
    private lateinit var binding: ActivityAppModeSelectionBinding
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppModeSelectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.btnCab.setOnClickListener {
            prefs.edit().putString("app_mode", "cab").apply()
            startActivity(Intent(this, LandingActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }

        binding.btnShuttle.setOnClickListener {
            prefs.edit().putString("app_mode", "shuttle").apply()
            startActivity(Intent(this, BusLoginActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }
    }
}
