package com.oncab.driver.Fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.databinding.FragmentTripSummaryBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class TripSummaryFragment : Fragment() {
    private var _binding: FragmentTripSummaryBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTripSummaryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.switchDutyStatus.setOnCheckedChangeListener { _, isChecked ->
            updateDutyStatus(isChecked)
        }

        binding.btnCompleteTrip.setOnClickListener {
            // reserved for future trip complete action
        }

        loadDriverProfile()
        loadEarningsSummary()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun getBusToken(): String {
        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        return prefs.getString("bus_token", "") ?: ""
    }

    private fun loadDriverProfile() {
        val token = getBusToken()
        if (token.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.getProfile("Bearer $token")
                val body = response.body()?.string() ?: ""
                val root = JSONObject(body)
                val data = root.optJSONObject("data") ?: JSONObject()

                val driverName = data.optString("name", "Driver")
                val mobile = data.optString("mobile", "")
                val email = data.optString("email", "")
                val onlineStatus = data.optString("online_status", "Offline")

                withContext(Dispatchers.Main) {
                    binding.tvDriverName.text = driverName
                    binding.tvDriverPhone.text = if (mobile.isNotEmpty()) mobile else "-"
                    binding.tvDriverEmail.text = if (email.isNotEmpty()) email else "-"
                    binding.tvDutyStatus.text = onlineStatus
                    binding.switchDutyStatus.isChecked = onlineStatus.equals("Online", ignoreCase = true)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun loadEarningsSummary() {
        val token = getBusToken()
        if (token.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.getEarnings("Bearer $token")
                val body = response.body()?.string() ?: ""
                val root = JSONObject(body)
                val data = root.optJSONObject("data") ?: JSONObject()

                val totalTrips = data.optInt("total_completed_trips", 0)
                val boardedPassengers = data.optInt("total_passengers_boarded", 0)
                val rating = data.optDouble("rating", 0.0)
                val dutyStatus = data.optString("duty_status", "Offline")
                val earnings = data.optString("total_earning", data.optString("earnings", "₹0"))

                withContext(Dispatchers.Main) {
                    binding.tvTripsCompleted.text = totalTrips.toString()
                    binding.tvPassengersBoarded.text = boardedPassengers.toString()
                    binding.tvRatingValue.text = String.format("%.1f", rating)
                    binding.tvTotalEarnings.text = earnings
                    binding.tvDutyStatus.text = dutyStatus
                    binding.switchDutyStatus.isChecked = dutyStatus.equals("Online", ignoreCase = true)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun updateDutyStatus(isOnline: Boolean) {
        val token = getBusToken()
        if (token.isEmpty()) return

        val dutyStatus = if (isOnline) "Online" else "Offline"
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.updateDutyStatus(
                    "Bearer $token",
                    mapOf("online_status" to dutyStatus)
                )
                if (response.isSuccessful) {
                    val body = response.body()?.string() ?: ""
                    val root = JSONObject(body)
                    val data = root.optJSONObject("data") ?: JSONObject()
                    val status = data.optString("online_status", dutyStatus)
                    withContext(Dispatchers.Main) {
                        binding.tvDutyStatus.text = status
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}