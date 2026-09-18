package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*



import android.content.Intent





import android.os.Bundle

import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.ui.registration.BlueBookActivity.Companion.PICK_IMAGE_REQUEST


import com.oncab.driver.Classes.RegistrationFlowManager


import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityNumberPlateImageBinding






class NumberPlateImageActivity : BaseActivity() {

    private lateinit var binding: ActivityNumberPlateImageBinding


    private var carid: String? = null



    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityNumberPlateImageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        carid = intent.getStringExtra("car_id")

        Toast.makeText(this, "$carid", Toast.LENGTH_SHORT).show()



        binding.nextFab.setOnClickListener {
            val nextIntent = RegistrationFlowManager.getNextActivity(this@NumberPlateImageActivity)
            if (nextIntent != null) {
                nextIntent.putExtra("car_id", carid ?: "")
                startActivity(nextIntent)
            } else {
                Toast.makeText(
                    this,
                    "Registration flow complete!",
                    Toast.LENGTH_SHORT
                ).show()
            }
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
            finish()
        }
    }



    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
    }
}




