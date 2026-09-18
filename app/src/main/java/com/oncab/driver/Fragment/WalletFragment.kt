package com.oncab.driver.Fragment

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.facebook.shimmer.ShimmerFrameLayout
import com.oncab.driver.Activity.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.Classes.NetworkUtils
import com.oncab.driver.Adapter.RechargeAdapter
import com.oncab.driver.Model.RechargePlanModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityWalletBinding
import org.json.JSONException
import org.json.JSONObject

class WalletFragment : Fragment(), View.OnClickListener {

    private var _binding: ActivityWalletBinding? = null
    private val binding get() = _binding!!
    private var adapter: RechargeAdapter? = null
    private var categoryLists: MutableList<RechargePlanModel> = ArrayList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = ActivityWalletBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.usageDetails.setOnClickListener(this)
        binding.rechargeForFriend.setOnClickListener(this)
        binding.rechargeHistory.setOnClickListener(this)
        binding.rechargePlan.setOnClickListener(this)
        binding.offer.setOnClickListener(this)
        binding.help.setOnClickListener(this)
        binding.rechargeNow.setOnClickListener(this)
        binding.WithdrawRequest.setOnClickListener(this)
        binding.btnInvite.setOnClickListener(this)

     /*   binding.recRecharge.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)*/
        fetchDriverHistoryAndPlans()
        fetchWalletBalance()

        binding.backBtn.setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.usageDetails -> startActivity(Intent(context, UsesDetalsActivity::class.java))
            R.id.rechargeForFriend -> startActivity(Intent(context, RechergeForFriendActivity::class.java))
            R.id.rechargeHistory -> startActivity(Intent(context, RechargeHistoryActivity::class.java))
            R.id.WithdrawRequest -> startActivity(Intent(context, BankTransferActivity::class.java))
            R.id.btnInvite -> startActivity(Intent(context, ReferralActivity::class.java))
            R.id.help -> startActivity(Intent(context, HelpActivity::class.java))
//            R.id.rechargeNow -> startActivity(Intent(context, RechargePlanActivity::class.java))
            R.id.offer -> startActivity(Intent(context, OfferActivity::class.java))
            R.id.rechargePlan -> Toast.makeText(context, "Recharge Plan feature is currently unavailable.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun fetchDriverHistoryAndPlans() {
        val sharedPreferences = requireActivity().getSharedPreferences("loginPref", android.content.Context.MODE_PRIVATE)
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverhistory, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        var hasRecharged = false
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            if (status.equals("200", ignoreCase = true)) {
                                val jsonArray = jsonObject.optJSONArray("data")
                                if (jsonArray != null && jsonArray.length() > 0) {
                                    for (i in 0 until jsonArray.length()) {
                                        val amountStr = jsonArray.optJSONObject(i)?.optString("amount", "0") ?: "0"
                                        val amount = amountStr.toDoubleOrNull() ?: 0.0
                                        if (amount > 0) {
                                            hasRecharged = true
                                            break
                                        }
                                    }
                                }
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                        getPlan(hasRecharged)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        getPlan(false)
                    }
                }
            }
        }
    }

    private fun getPlan(hasRecharged: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.rechargePlan, mapOf("type" to "Most Recharged"))
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.getString("status")
                            categoryLists.clear()
                            Log.e("Data", jsonObject.toString())

                            if (!hasRecharged) {
                                categoryLists.add(RechargePlanModel(
                                   /* "signup_offer",
                                    "Signup Offer",
                                    "240",
                                    "Offer will be valid for one time recharge, which is also your first recharge",
                                    "10"*/
                                ))
                            }

                            if (status.equals("200", ignoreCase = true)) {
                                val jsonArray = jsonObject.getJSONArray("data")
                                for (i in 0 until jsonArray.length()) {
                                    val obj = jsonArray.getJSONObject(i)
                                    categoryLists.add(RechargePlanModel(
                                        obj.getString("id"),
                                        obj.getString("name"),
                                        obj.getString("amount"),
                                        obj.getString("description"),
                                        obj.getString("validity")
                                    ))
                                }
                            } else {
                                if (hasRecharged) {
                                    (activity as? BaseActivity)?.showAlert("No recharge plans available at the moment.")
                                }
                            }
                            adapter = RechargeAdapter(categoryLists)
                           /* binding.recRecharge.adapter = adapter*/
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            (activity as? BaseActivity)?.showAlert("Unable to process plan data.")
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        (activity as? BaseActivity)?.showAlert("Network connection error while fetching plans.")
                    }
                }
            }
        }
    }

    private fun fetchWalletBalance() {
        val context = context ?: return
        val sharedPreferences = requireActivity().getSharedPreferences("loginPref", android.content.Context.MODE_PRIVATE)
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""

        if (driverId.isEmpty()) return
        if (_binding == null) return

        // Show Shimmer, Hide Content and Error
        binding.shimmerView.startShimmer()
        binding.shimmerView.visibility = View.VISIBLE
        binding.contentScroll.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (!NetworkUtils.isNetworkAvailable(context)) {
                    withContext(Dispatchers.Main) {
                        showErrorLayout()
                    }
                    return@launch
                }

                // Use the driver-wallet-summary API
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverprofile, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (_binding == null) return@withContext
                    
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status", "")
                            
                            if (status == "200") {
                                val data = jsonObject.optJSONObject("data")
                                if (data != null) {
                                    val balanceStr = data.optString("wallet_balance", "0")
                                    val rewardsStr = data.optString("total_earning_in_app", "0")
                                    
                                    val balance = balanceStr.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
                                    val rewards = rewardsStr.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
                                    val total = balance + rewards

                                    binding.todayEarning.text = "₹${balance.toInt()}"
                                    binding.rewardsBalanceTv.text = "₹${rewards.toInt()}"
                                    binding.totalBalanceTv.text = "₹${total.toInt()}"

                                    // Update Progress Bar
                                    val totalWeight = 100f
                                    if (total > 0) {
                                        val walletWeight = ((balance / total) * 100).toFloat().coerceIn(10f, 90f)
                                        val rewardsWeight = totalWeight - walletWeight
                                        
                                        val walletParams = binding.walletProgress.layoutParams as android.widget.LinearLayout.LayoutParams
                                        walletParams.weight = walletWeight
                                        binding.walletProgress.layoutParams = walletParams
                                        
                                        val rewardsParams = binding.rewardsProgress.layoutParams as android.widget.LinearLayout.LayoutParams
                                        rewardsParams.weight = rewardsWeight
                                        binding.rewardsProgress.layoutParams = rewardsParams
                                    } else {
                                        val walletParams = binding.walletProgress.layoutParams as android.widget.LinearLayout.LayoutParams
                                        walletParams.weight = 50f
                                        binding.walletProgress.layoutParams = walletParams
                                        
                                        val rewardsParams = binding.rewardsProgress.layoutParams as android.widget.LinearLayout.LayoutParams
                                        rewardsParams.weight = 50f
                                        binding.rewardsProgress.layoutParams = rewardsParams
                                    }

                                    showContentLayout()
                                } else {
                                    showContentLayout() 
                                }
                            } else {
                                if (status == "401") {
                                    (activity as? BaseActivity)?.showAlert("Session expired. Please login again.")
                                }
                                showContentLayout() 
                            }
                        } catch (e: JSONException) {
                            showContentLayout()
                        }
                    } else {
                        showContentLayout()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (_binding == null) return@withContext
                    if (e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException) {
                        showErrorLayout()
                    } else {
                        showContentLayout()
                    }
                }
            }
        }

        binding.networkNotFound.retryBtn.setOnClickListener {
            fetchWalletBalance()
            fetchDriverHistoryAndPlans()
        }
    }

    private fun showContentLayout() {
        binding.shimmerView.stopShimmer()
        binding.shimmerView.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE
        binding.contentScroll.visibility = View.VISIBLE
    }

    private fun showErrorLayout() {
        binding.shimmerView.stopShimmer()
        binding.shimmerView.visibility = View.GONE
        binding.contentScroll.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}




