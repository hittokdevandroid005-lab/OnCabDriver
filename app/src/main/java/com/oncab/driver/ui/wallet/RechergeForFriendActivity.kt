package com.oncab.driver.ui.wallet

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.databinding.ActivityRechargeForFriendBinding

class RechergeForFriendActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRechargeForFriendBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRechargeForFriendBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.backBtn.setOnClickListener { finish() }

        binding.proceed.setOnClickListener {
            val friendId = binding.driverId.text.toString().trim()
            if (friendId.isEmpty()) {
                android.widget.Toast.makeText(this, "Please enter a valid Driver ID", android.widget.Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            
            val intent = android.content.Intent(this, RechargePlanActivity::class.java)
            intent.putExtra("friend_id", friendId)
            startActivity(intent)
        }
    }
}



