package com.oncab.driver.Fragment

import android.content.Context.MODE_PRIVATE
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.Classes.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.facebook.shimmer.ShimmerFrameLayout
import com.oncab.driver.Network.Urls
import timber.log.Timber
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityEarningBinding
import com.oncab.driver.ui.referral.ReferralActivity
import com.oncab.driver.ui.wallet.BankTransferActivity
import com.oncab.driver.ui.wallet.EarningHistory
import com.oncab.driver.ui.wallet.IncentiveActivity
import com.oncab.driver.ui.wallet.TodayCompletedRidesActivity
import org.json.JSONObject
import java.util.Calendar
import java.util.HashMap

class EarningFragment : Fragment(), View.OnClickListener {

    private var _binding: ActivityEarningBinding? = null
    private val binding get() = _binding!!
    private lateinit var sharedPreferences: SharedPreferences

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = ActivityEarningBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sharedPreferences = requireContext().getSharedPreferences("loginPref", MODE_PRIVATE)
        
        binding.referEarn.setOnClickListener(this)
        binding.earningHistory.setOnClickListener(this)
        binding.incentives.setOnClickListener(this)
        binding.bankTransfer.setOnClickListener(this)
        binding.backBtn.setOnClickListener(this)
        binding.materialCardView.setOnClickListener(this)
        binding.arrowBtn.setOnClickListener(this)

        // Set current date
        val today = Calendar.getInstance()
        binding.today.text = "Today, " + DateFormat.format("d MMM", today)

        fetchEarningStats()
    }

    private fun fetchEarningStats() {
        val context = context ?: return
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return
        if (_binding == null) return

        // Reset UI to loading state
        binding.shimmerView.startShimmer()
        binding.shimmerView.visibility = View.VISIBLE
        binding.contentScroll.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // 1. Local Network Check
                if (!NetworkUtils.isNetworkAvailable(context)) {
                    withContext(Dispatchers.Main) {
                        showErrorLayout()
                    }
                    return@launch
                }

                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverprofile, mapOf("driver_id" to driverId))
                
                withContext(Dispatchers.Main) {
                    if (_binding == null) return@withContext
                    
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            
                            if (status == "200") {
                                val dataElement = jsonObject.opt("data")
                                val data = when (dataElement) {
                                    is JSONObject -> dataElement
                                    is org.json.JSONArray -> if (dataElement.length() > 0) dataElement.getJSONObject(0) else null
                                    else -> null
                                }
                                
                                if (data != null) {
                                    val todayEarnings = data.optString("todaysEarning", "0")
                                    val todayRides = data.optString("rideCompletedToday", "0")
                                    
                                    binding.todayEarning.text = "₹ $todayEarnings"
                                    binding.completedRides.text = "$todayRides Rides completed"

                                    // Success: Show content
                                    showContentLayout()
                                } else {
                                    showContentLayout()
                                }
                            } else {
                                // Handled specific status codes without showing "No Network"
                                if (status == "401") {
                                    (activity as? BaseActivity)?.showAlert("Session expired. Please log in again.")
                                }
                                showContentLayout() 
                            }
                        } catch (e: Exception) {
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
            fetchEarningStats()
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

    override fun onClick(view: View) {
        when (view.id) {
            R.id.referEarn -> startActivity(Intent(context, ReferralActivity::class.java))
            R.id.earningHistory -> startActivity(Intent(context, EarningHistory::class.java))
            R.id.materialCardView, R.id.arrowBtn -> {
                // Open dedicated completed rides page for today
                startActivity(Intent(context, TodayCompletedRidesActivity::class.java))
            }
            R.id.incentives -> startActivity(Intent(context, IncentiveActivity::class.java))
            R.id.bankTransfer -> startActivity(Intent(context, BankTransferActivity::class.java))
            R.id.backBtn -> activity?.onBackPressed()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}



