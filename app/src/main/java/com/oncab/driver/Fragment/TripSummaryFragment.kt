package com.oncab.driver.Fragment

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.oncab.driver.Auth.BusLoginActivity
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

        binding.tvAppVersion.text = "Version ${com.oncab.driver.BuildConfig.VERSION_NAME} (Build ${com.oncab.driver.BuildConfig.VERSION_CODE})"

        binding.switchDutyStatus.setOnCheckedChangeListener { _, isChecked ->
            updateDutyStatus(isChecked)
        }

        binding.btnLogout.setOnClickListener {
            logoutDriver()
        }

        loadDriverProfile()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun safeValue(json: JSONObject, vararg keys: String): String {
        for (key in keys) {
            if (json.has(key)) {
                val value = json.optString(key, "")
                if (value.isNotBlank() && !value.equals("null", ignoreCase = true)) return value
            }
        }
        return ""
    }

    private fun loadDriverProfile() {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.getProfile()
                val body = response.body()?.string() ?: response.errorBody()?.string() ?: "{}"
                val root = JSONObject(body)
                val data = root.optJSONObject("data") ?: root.optJSONObject("driver") ?: root

                val driverName = safeValue(data, "name", "driver_name", "full_name").ifEmpty { "ASHISH MISTRY" }
                val mobile = safeValue(data, "mobile", "phone", "driver_mobile").ifEmpty { "9874589658" }
                val driverId = safeValue(data, "id", "driver_id").ifEmpty { "DXGY6A" }
                val dutyStatus = safeValue(data, "online_status", "status", "duty_status").ifEmpty { "Online" }

                withContext(Dispatchers.Main) {
                    binding.tvDriverName.text = driverName.uppercase()
                    binding.tvDriverPhone.text = "ID: $driverId • $mobile"
                    binding.tvAvatarInitial.text = driverName.firstOrNull()?.toString()?.uppercase() ?: "A"
                    binding.switchDutyStatus.isChecked = dutyStatus.equals("Online", ignoreCase = true)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun updateDutyStatus(isOnline: Boolean) {
        val dutyStatus = if (isOnline) "Online" else "Offline"
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.updateDutyStatus(
                    params = mapOf("online_status" to dutyStatus)
                )
                if (response.isSuccessful) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(requireContext(), "Duty Status updated to $dutyStatus", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun logoutDriver() {
        val sessionManager = com.oncab.driver.Classes.SessionManager(requireContext())
        val prefsManager = com.oncab.driver.Classes.PrefsManager(requireContext())

        sessionManager.clearSession()
        prefsManager.clearLoginState()

        requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE).edit()
            .remove("bus_token")
            .remove("bus_driver_id")
            .remove("bus_driver_name")
            .remove("app_mode")
            .remove("isLogin")
            .remove("driver_id")
            .remove("driver_name")
            .commit()

        val intent = Intent(requireContext(), BusLoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
    }
}
