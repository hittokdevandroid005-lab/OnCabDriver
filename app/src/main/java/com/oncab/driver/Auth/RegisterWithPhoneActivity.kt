package com.oncab.driver.Auth

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityRegisterWithPhoneBinding

class RegisterWithPhoneActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterWithPhoneBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterWithPhoneBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.backBtn.setOnClickListener {
            onBackPressed()
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        }

        binding.btnContinueWithPhoneNumber.setOnClickListener {
            startActivity(Intent(applicationContext, Register1::class.java))
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
    }
}
