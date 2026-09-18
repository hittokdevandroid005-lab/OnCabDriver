package com.oncab.driver.ui.misc

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.Classes.FacebookAnalyticsHelper
import com.oncab.driver.databinding.ActivityHelpBinding

class HelpActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHelpBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHelpBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Log Facebook Contact Event
        FacebookAnalyticsHelper.logContact(this)

        binding.backBtn.setOnClickListener { finish() }

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val driverId = sharedPreferences.getString("driver_id", "N/A")
        val driverName = sharedPreferences.getString("name", "Driver")
        val driverMobile = sharedPreferences.getString("mobile", "N/A")

        val emailBody = """
            Hello OnCab Support,
            
            I need assistance with:
            [Describe your issue here]
            
            ---
            Driver Details:
            Name: $driverName
            ID: $driverId
            Mobile: $driverMobile
        """.trimIndent()

        binding.emailUs.setOnClickListener {
            val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:support@oncab.com")
                putExtra(Intent.EXTRA_SUBJECT, "OnCab Driver Help Request - ID: $driverId")
                putExtra(Intent.EXTRA_TEXT, emailBody)
            }
            try {
                startActivity(Intent.createChooser(emailIntent, "Send Email"))
            } catch (_: Exception) {
                Toast.makeText(this, "No email app found", Toast.LENGTH_SHORT).show()
            }
        }

        binding.chatUs.setOnClickListener {
            val chatIntent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:support@oncab.com")
                putExtra(Intent.EXTRA_SUBJECT, "OnCab Driver Chat Request - ID: $driverId")
                putExtra(Intent.EXTRA_TEXT, emailBody)
            }
            try {
                startActivity(Intent.createChooser(chatIntent, "Send Email"))
            } catch (_: Exception) {
                Toast.makeText(this, "No email app found", Toast.LENGTH_SHORT).show()
            }
        }
    }
}



