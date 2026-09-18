package com.oncab.driver.ui.misc

import android.app.Activity
import android.os.Bundle
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import android.content.Intent
import com.oncab.driver.R

// Simple wrapper around CaptureActivity to return scanned code
class ScanBarcodeActivity : CaptureActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Using default CaptureActivity UI provided by ZXing embedded
    }
}
