package com.oncab.driver.ui.wallet

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.Activity
import android.app.ProgressDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.OfferDetailsAdapter
import com.oncab.driver.Model.OfferModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.Classes.FacebookAnalyticsHelper
import com.oncab.driver.databinding.PlanDetailsLayoutBinding
import com.razorpay.Checkout
import com.razorpay.PaymentResultListener
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RechargeDetails : AppCompatActivity(), PaymentResultListener {

    private lateinit var binding: PlanDetailsLayoutBinding
    private var adapter: OfferDetailsAdapter? = null
    private var categoryLists: MutableList<OfferModel> = ArrayList()
    private lateinit var sharedPreferences: SharedPreferences
    private var rechargeId: String? = null
    private var appliedOfferId: String = ""
    private var appliedDiscount: String = "0"
    private var finalAmountToCharge: String = "0"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = PlanDetailsLayoutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initView()

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.offerRecycler.layoutManager = LinearLayoutManager(applicationContext)
        val dividerItemDecoration = DividerItemDecoration(applicationContext, DividerItemDecoration.VERTICAL)
        ResourcesCompat.getDrawable(resources, R.drawable.recycler_divider, null)?.let {
            dividerItemDecoration.setDrawable(it)
        }
        binding.offerRecycler.addItemDecoration(dividerItemDecoration)
        getPlan()

        binding.rechargeNow.setOnClickListener { startPayment() }
        binding.closeBtn.setOnClickListener { finish() }
    }

    fun startPayment() {
        // Log Facebook Add Payment Info (Attempt)
        FacebookAnalyticsHelper.logAddPaymentInfo(this, true)

        val checkout = Checkout()
        // Razorpay Live Key
        checkout.setKeyID("rzp_live_SuOIUky4cC39PF")
        // Use official App Icon
        checkout.setImage(R.mipmap.ic_logo)

        // Fetch dynamic data from shared preferences for a professional checkout experience
        val driverName = sharedPreferences.getString("driver_name", "OnCab Partner") ?: "OnCab Partner"
        val driverEmail = sharedPreferences.getString("driver_email", "") ?: "support@oncab.in"
        val driverMobile = sharedPreferences.getString("Phone", "") ?: ""

        val amount = (finalAmountToCharge.toDouble().toInt()) * 100
        try {
            val options = JSONObject().apply {
                put("name", "OnCab Driver Recharge")
                put("description", "Recharge for Plan: ${binding.planDuration.text}")
                // Restoring Orange Theme for Razorpay
                put("theme.color", "#FF9801") 
                put("currency", "INR")
                put("amount", amount.toString())
                put("prefill.email", driverEmail)
                put("prefill.contact", driverMobile)
                // Removed problematic external image URL to allow mipmap icon to show
                put("retry", JSONObject().apply {
                    put("enabled", true)
                    put("max_count", 4)
                })
            }
            checkout.open(this, options)

            // Log Facebook Initiate Checkout
            FacebookAnalyticsHelper.logInitiateCheckout(this, "Plan Recharge", rechargeId ?: "Unknown", finalAmountToCharge.toDouble())

        } catch (e: Exception) {
            Log.e("Razorpay", "Error starting Razorpay checkout", e)
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPaymentSuccess(paymentId: String) {
        val progressDialog = ProgressDialog(this).apply {
            setMessage("Verifying payment with OnCab server...")
            setCancelable(false)
            show()
        }

        val friendId = intent.getStringExtra("friend_id")
        val params = mapOf(
            "recharge_id" to (rechargeId ?: ""),
            "driver_id" to (sharedPreferences.getString("driver_id", "") ?: ""),
            "payment_id" to paymentId,
            "offer_id" to appliedOfferId,
            "offer_discount_amount" to appliedDiscount,
            "type" to if (!friendId.isNullOrEmpty()) "friend" else "self",
            "friend_id" to (friendId ?: "")
        )

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverRecharge, params)
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    if (response.isSuccessful) {
                        try {
                            val obj1 = JSONObject(response.body()?.string() ?: "")
                            val status = obj1.optString("status")
                            val message = obj1.optString("message", "Payment Verified Successfully")
                            
                            if (status == "200" || status.equals("success", true)) {
                                // Log Facebook Purchase
                                FacebookAnalyticsHelper.logPurchase(this@RechargeDetails, finalAmountToCharge.toDouble(), "INR", "Plan Recharge", rechargeId ?: "Unknown")

                                Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                    finish()
                                }, 1000)
                            } else {
                                Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            Toast.makeText(applicationContext, "Server verification failed. Please contact support.", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Log.e("PaymentVerify", "Error code: ${response.code()}")
                        Toast.makeText(applicationContext, "Network error. Please note your Payment ID: $paymentId and contact support.", Toast.LENGTH_LONG).show() 
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    Log.e("PaymentVerify", "Exception: $e")
                    Toast.makeText(applicationContext, "Network error. Please note your Payment ID: $paymentId and contact support.", Toast.LENGTH_LONG).show() 
                }
            }
        }
    }

    override fun onPaymentError(i: Int, s: String) {
        Toast.makeText(this, "Payment Failed: $s", Toast.LENGTH_SHORT).show()
    }

    private fun initView() {
        binding.planPrice.text = "₹ ${intent.getStringExtra("amount")}"
        binding.planValidityDays.text = "${intent.getStringExtra("validity")} days"
        binding.planPrice2.text = "₹ ${intent.getStringExtra("amount")}"
        binding.planDuration.text = "${intent.getStringExtra("validity")} days"
        binding.planDescription.text = intent.getStringExtra("desc")
        rechargeId = intent.getStringExtra("id")
        finalAmountToCharge = intent.getStringExtra("amount") ?: "0"
    }

    private fun getPlan() {
        val params = mapOf(
            "driver_id" to (sharedPreferences.getString("driver_id", "") ?: ""),
            "amount" to (intent.getStringExtra("amount") ?: "")
        )

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.rechargeoffer, params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val jsonObject = JSONObject(response.body()?.string() ?: "")
                            val status = jsonObject.optString("status")
                            categoryLists.clear()

                            if (status == "200") {
                                val jsonArray = jsonObject.getJSONArray("data")
                                for (i in 0 until jsonArray.length()) {
                                    val obj = jsonArray.getJSONObject(i)
                                    categoryLists.add(OfferModel(
                                        obj.getString("id"),
                                        obj.getString("name"),
                                        obj.getString("amount"),
                                        obj.getString("offer_type"),
                                        obj.getString("description")
                                    ))
                                }
                                setAdapter()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        Log.e("GetPlan", "Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e("GetPlan", "Exception: $e")
                }
            }
        }
    }

    private fun setAdapter() {
        adapter = OfferDetailsAdapter(categoryLists)
        binding.offerRecycler.adapter = adapter
        adapter?.setOnItemClickListner(object : OfferDetailsAdapter.OnItemClickListner {
            override fun addCoupon(offerId: String?, amount: String?, position: Int, view: View?) {
                offerId?.let { callApi(it, view!!) }
            }
        })
    }

    private fun callApi(offerId: String, view: View) {
        val progressBar = view.findViewById<ProgressBar>(R.id.progressBar1)
        val offerAppliedText = view.findViewById<TextView>(R.id.offerAppliedText)
        val tick = view.findViewById<ImageView>(R.id.tick)
        val applyOffer = view.findViewById<ConstraintLayout>(R.id.applyOffer)

        val params = mapOf(
            "driver_id" to (sharedPreferences.getString("driver_id", "") ?: ""),
            "offer_id" to offerId,
            "recharge_id" to (rechargeId ?: "")
        )

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.offerApply, params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val jsonObject = JSONObject(response.body()?.string() ?: "")
                            val status = jsonObject.optString("status")

                            if (status == "200") {
                                val jsonObject1 = jsonObject.getJSONObject("data")
                                val rechargeAmount = jsonObject1.getString("recharge_amount")
                                val discountOfferAmount = jsonObject1.getString("discount_offer_amount")

                                progressBar.visibility = View.GONE
                                offerAppliedText.text = "Applied"
                                tick.visibility = View.VISIBLE
                                applyOffer.isEnabled = false
                                
                                appliedOfferId = offerId
                                appliedDiscount = discountOfferAmount
                                finalAmountToCharge = rechargeAmount

                                binding.planPrice.text = "₹ $rechargeAmount"
                                binding.offerDiscount.text = "₹ $discountOfferAmount"
                                binding.constraintLayout13.visibility = View.VISIBLE
                                binding.OfferDescription.text = "You will get ₹$discountOfferAmount discount on this plan"
                            } else {
                                Toast.makeText(applicationContext, "Offer Error: $status", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        Log.e("ApplyOffer", "Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e("ApplyOffer", "Exception: $e")
                }
            }
        }
    }
}







