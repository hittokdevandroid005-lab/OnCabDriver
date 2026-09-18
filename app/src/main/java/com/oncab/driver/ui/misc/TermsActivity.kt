package com.oncab.driver.ui.misc

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.Network.Urls
import com.oncab.driver.databinding.TermAndConditionLayoutBinding

class TermsActivity : AppCompatActivity() {

    private lateinit var binding: TermAndConditionLayoutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = TermAndConditionLayoutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.webView.loadUrl(Urls.terms)
    }
}



