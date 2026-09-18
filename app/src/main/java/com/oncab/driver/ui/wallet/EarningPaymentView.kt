package com.oncab.driver.ui.wallet

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.EarningAndPaymentViewBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import com.oncab.driver.ui.main.Dashboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Log
import timber.log.Timber

class EarningPaymentView : AppCompatActivity() {

    private lateinit var binding: EarningAndPaymentViewBinding
    private var orderId: String = ""
    private var customerId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = EarningAndPaymentViewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        
        // 1. Recover Trip Identifiers
        val rawId = intent.getStringExtra("order_id") 
            ?: sharedPreferences.getString("current_order_id", "") 
            ?: ""
        orderId = rawId.replace("#", "").replace("/", "").trim()
        
        if (orderId == "null") orderId = ""

        // Priority for display: explicit human-readable ID > database ID
        val displayId = intent.getStringExtra("display_order_id")?.takeIf { it != "null" }
            ?: orderId

        customerId = intent.getStringExtra("customer_user_id") ?: sharedPreferences.getString("customer_user_id", "") ?: ""

        Timber.tag("TRIP_FINAL_SYNC").d("Initializing EarningPaymentView for Order: $orderId (Display: $displayId)")

        // 2. Load Data from Intent (Priority) or Fallback
        val amount = intent.getStringExtra("amount") ?: "0"
        val originalFare = intent.getStringExtra("original_fare") ?: "0"
        val offerDiscount = intent.getStringExtra("offer_discount") ?: "0"
        val userWalletUsed = intent.getStringExtra("user_wallet_used") ?: "0"
        val totalPaid = intent.getStringExtra("total_paid") ?: "0"
        val driverCredit = intent.getStringExtra("driver_wallet_credit") ?: "0"

        val dest = intent.getStringExtra("destination")?.takeIf { it.isNotEmpty() }
            ?: sharedPreferences.getString("destination", "") ?: ""

        val source = intent.getStringExtra("source")?.takeIf { it.isNotEmpty() }
            ?: sharedPreferences.getString("source", "") ?: ""

        val payMode = intent.getStringExtra("payment_type")?.takeIf { it.isNotEmpty() }
            ?: sharedPreferences.getString("payment_type", "CASH") ?: "CASH"

        // 3. Populate UI immediately
        val displayTotal = if (totalPaid == "0" || totalPaid == "") amount else totalPaid
        updateUIWithData(originalFare, offerDiscount, userWalletUsed, amount, displayTotal, driverCredit)
        
        binding.tvOrderIdDisplay.text = "Booking ID: #$displayId"
        binding.orderId.text = payMode.uppercase()

        if (source.isNotEmpty()) {
            binding.tvPickupDisplay.text = source
        }

        if (dest.isNotEmpty()) {
            binding.tvDestinationDisplay.text = dest
        }

        // Show alert if required
        if (intent.getBooleanExtra("show_alert", false)) {
            val title = intent.getStringExtra("alert_title") ?: "Trip Status"
            val msg = intent.getStringExtra("alert_message") ?: ""
            showCompletionAlert(title, msg)
        }

        binding.collectCash.setOnClickListener {
            showRatingDialog()
        }

        // 4. Final Verification Sync (Only if data from Intent was somehow missing)
        if (amount == "0" || originalFare == "0") {
            fetchFinalFareLive()
        }
    }

    private fun updateUIWithData(original: String, offer: String, wallet: String, cash: String, total: String, credit: String) {
        val cashD = cash.toDoubleOrNull() ?: 0.0
        val walletD = wallet.toDoubleOrNull() ?: 0.0
        val offerD = offer.toDoubleOrNull() ?: 0.0
        val totalD = total.toDoubleOrNull() ?: 0.0
        
        // Robust Mathematical Calculation for Original Fare:
        // Original Fare should always be the sum of Cash + Wallet Used + Offer Discount.
        val calculatedOriginal = cashD + walletD + offerD
        val displayOriginal = if (calculatedOriginal > 0) formatFare(calculatedOriginal) else original

        binding.tvOriginalFare.text = "₹$displayOriginal"
        
        if (offerD > 0.01) {
            binding.offerDiscountRow.visibility = View.VISIBLE
            binding.tvOfferDiscount.text = "-₹${formatFare(offerD)}"
        } else {
            binding.offerDiscountRow.visibility = View.GONE
        }

        if (walletD > 0.01) {
            binding.userWalletRow.visibility = View.VISIBLE
            binding.tvUserWalletUsed.text = "-₹${formatFare(walletD)}"
        } else {
            binding.userWalletRow.visibility = View.GONE
        }

        val creditD = credit.toDoubleOrNull() ?: 0.0
        if (creditD > 0.01) {
            binding.driverCreditRow.visibility = View.VISIBLE
            binding.tvDriverWalletCredit.text = "+₹${formatFare(creditD)}"
        } else {
            binding.driverCreditRow.visibility = View.GONE
        }

        // Total User Paid is the sum of Cash + Wallet Used (before platform discount)
        val finalTotalPaid = if (totalD > 0) totalD else (cashD + walletD)
        binding.tvCompleteTotalFare.text = "₹${formatFare(finalTotalPaid)}"
        
        binding.payableAmount.text = "₹${formatFare(cashD)}"
        binding.payableAmount2.text = "₹${formatFare(cashD)}"
    }

    private fun formatFare(amount: Double): String {
        return if (amount % 1.0 == 0.0) {
            amount.toInt().toString()
        } else {
            String.format(java.util.Locale.ENGLISH, "%.2f", amount)
        }
    }

    private fun showCompletionAlert(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun fetchFinalFareLive() {
        val driverId = getSharedPreferences("loginPref", MODE_PRIVATE).getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.drivercurrentorderstatus, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val json = JSONObject(response.body()?.string() ?: "")
                        if (json.optString("status") == "200") {
                            val dataElement = json.opt("data")
                            val inner = when (dataElement) {
                                is JSONObject -> dataElement
                                is org.json.JSONArray -> if (dataElement.length() > 0) dataElement.getJSONObject(0) else null
                                else -> null
                            }
                            
                            inner?.let {
                                val details = it.optJSONObject("order_details") ?: it
                                val breakdown = details.optJSONObject("payment_breakdown")
                                
                                // Robust extraction helper
                                fun getVal(key: String, fallbackKey: String = ""): String {
                                    val v1 = breakdown?.opt(key)
                                    if (v1 != null && v1.toString() != "null") return v1.toString()
                                    
                                    val v2 = details.opt(key)
                                    if (v2 != null && v2.toString() != "null") return v2.toString()
                                    
                                    if (fallbackKey.isNotEmpty()) {
                                        val v3 = details.opt(fallbackKey)
                                        if (v3 != null && v3.toString() != "null") return v3.toString()
                                    }
                                    return "0"
                                }

                                val original = getVal("original_fare")
                                val offer = getVal("offer_discount")
                                val wallet = getVal("user_wallet_used")
                                val cash = getVal("cash_payment", "user_paid_amount")
                                val total = getVal("total_paid", "user_paid_amount")
                                val credit = getVal("driver_wallet_credit", "wallet_credited")

                                // Only update if we got actual payment info to avoid overwriting with zeros
                                if (cash.isNotEmpty() && cash != "0") {
                                    updateUIWithData(original, offer, wallet, cash, total, credit)
                                }

                                val sourceVal = details.optString("source", details.optString("source_address", ""))
                                val destVal = details.optString("destination", details.optString("destination_address", ""))
                                
                                if (sourceVal.isNotEmpty()) binding.tvPickupDisplay.text = sourceVal
                                if (destVal.isNotEmpty()) binding.tvDestinationDisplay.text = destVal
                            }
                        }
                    }
                }
            } catch (e: Exception) { Timber.tag("TRIP_SYNC").e("Live Fetch Error: ${e.message}") }
        }
    }

    private fun showRatingDialog() {
        val layoutView = layoutInflater.inflate(R.layout.dialog_rating_user, null)
        val dialog = AlertDialog.Builder(this).setView(layoutView).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCancelable(false)

        val btnSubmit = layoutView.findViewById<AppCompatButton>(R.id.btnSubmitRating)
        val btnClose = layoutView.findViewById<android.widget.ImageView>(R.id.btnClose)
        val ratingBar = layoutView.findViewById<android.widget.RatingBar>(R.id.ratingBar)

        btnSubmit?.setOnClickListener {
            val rating = ratingBar?.rating ?: 0f
            if (rating == 0f) {
                Toast.makeText(this, "Please give a rating", Toast.LENGTH_SHORT).show()
            } else {
                submitRatingAndEndTrip(rating)
                dialog.dismiss()
            }
        }

        btnClose?.setOnClickListener {
            dialog.dismiss()
            // Even if they skip rating, trip was already completed in AcceptActivity
            // So we just clear local data and go home
            clearTripData()
            val intent = Intent(applicationContext, Dashboard::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }

        dialog.show()
    }

    private fun submitRatingAndEndTrip(rating: Float) {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        
        if (orderId.isEmpty()) {
            Toast.makeText(this, "Order ID missing, skipping rating.", Toast.LENGTH_SHORT).show()
            clearTripData()
            startActivity(Intent(applicationContext, Dashboard::class.java).apply { 
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK 
            })
            finish()
            return
        }

        // Phase 11: Submit Rating
        val ratingParams = mapOf(
            "user_id" to customerId,
            "driver_id" to driverId,
            "order_id" to orderId,
            "booking_id" to orderId,
            "type" to "Driver",
            "rating" to rating.toInt().toString(),
            "review" to "Ride completed"
        )

        val progressDialog = ProgressDialog(this).apply {
            setMessage("Submitting feedback...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Submit Rating
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.userRating, ratingParams)
                
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    clearTripData()
                    Toast.makeText(this@EarningPaymentView, "Thank you for your feedback!", Toast.LENGTH_SHORT).show()
                    
                    val intent = Intent(applicationContext, Dashboard::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    clearTripData()
                    startActivity(Intent(applicationContext, Dashboard::class.java).apply { 
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK 
                    })
                    finish()
                }
            }
        }
    }

    private fun clearTripData() {
        getSharedPreferences("loginPref", MODE_PRIVATE).edit().apply {
            remove("current_trip_status"); remove("current_order_id"); remove("driver_stack_id")
            remove("s_lat"); remove("s_long"); remove("d_lat"); remove("d_long")
            remove("amount"); remove("total_fare"); remove("wallet_amount_used")
            remove("name"); remove("user_mobile"); remove("source"); remove("destination")
            remove("customer_user_id")
            apply()
        }
    }
}
