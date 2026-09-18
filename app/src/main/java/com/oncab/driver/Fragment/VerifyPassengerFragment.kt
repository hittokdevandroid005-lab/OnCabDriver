package com.oncab.driver.Fragment

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.zxing.integration.android.IntentIntegrator
import com.oncab.driver.Network.ApiClient
import com.oncab.driver.R
import com.oncab.driver.databinding.FragmentVerifyPassengerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class VerifyPassengerFragment : Fragment() {

    private var _binding: FragmentVerifyPassengerBinding? = null
    private val binding get() = _binding!!
    private var currentBookingId: String = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentVerifyPassengerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Indigo theme visual adjustments if needed here
        
        binding.cardScanner.setOnClickListener {
            startQrScanner()
        }

        binding.btnVerify.setOnClickListener {
            val pin = binding.etPin.text?.toString() ?: ""
            if (pin.length < 4) {
                Toast.makeText(requireContext(), "Please enter 4-digit PIN", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            confirmBoarding(pin)
        }
    }

    private fun startQrScanner() {
        // Use IntentIntegrator for reliable result delivery
        val integrator = IntentIntegrator.forSupportFragment(this)
        integrator.setPrompt("Scan Passenger Ticket QR")
        integrator.setOrientationLocked(false)
        integrator.setBeepEnabled(true)
        integrator.initiateScan()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (result != null) {
            if (result.contents == null) {
                Toast.makeText(requireContext(), "Scan Cancelled", Toast.LENGTH_SHORT).show()
            } else {
                handleScannedCode(result.contents)
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun handleScannedCode(code: String) {
        val prefs = requireContext().getSharedPreferences("loginPref", 0)
        // Assignment ID is critical for bus-driver APIs
        val assignmentId = prefs.getString("assignment_id", "") ?: ""

        if (assignmentId.isEmpty()) {
            Toast.makeText(requireContext(), "Assignment ID not found. Please refresh schedules.", Toast.LENGTH_LONG).show()
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Strict adherence to API documentation provided by user
                val params = mapOf(
                    "assignment_id" to assignmentId,
                    "boarding_pass_code" to code
                )
                
                val response = ApiClient.apiService.scanBoardingPass(params)
                val responseStr = response.body()?.string() ?: response.errorBody()?.string() ?: ""
                
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val json = JSONObject(responseStr)
                        val data = json.optJSONObject("data")
                        currentBookingId = data?.optString("booking_id") ?: ""
                        
                        val passengerName = data?.optString("passenger_name") ?: "Passenger"
                        Toast.makeText(requireContext(), "Verified: $passengerName. Please enter PIN.", Toast.LENGTH_LONG).show()
                        
                        // Focus on PIN entry
                        binding.etPin.requestFocus()
                    } else {
                        val msg = try { JSONObject(responseStr).optString("message", "Scan failed") } catch(e:Exception) { "Scan failed" }
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network Error during scan", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun confirmBoarding(pin: String) {
        if (currentBookingId.isEmpty()) {
            Toast.makeText(requireContext(), "Please scan ticket QR first", Toast.LENGTH_SHORT).show()
            return
        }

        val prefs = requireContext().getSharedPreferences("loginPref", 0)
        val assignmentId = prefs.getString("assignment_id", "") ?: ""

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "assignment_id" to assignmentId,
                    "booking_id" to currentBookingId,
                    "boarding_pin" to pin
                )
                
                val response = ApiClient.apiService.confirmBoarding(params)
                val responseStr = response.body()?.string() ?: response.errorBody()?.string() ?: ""

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        Toast.makeText(requireContext(), "Boarding Confirmed Successfully!", Toast.LENGTH_LONG).show()
                        // Reset for next passenger
                        binding.etPin.text?.clear()
                        currentBookingId = ""
                    } else {
                        val msg = try { JSONObject(responseStr).optString("message", "Confirmation failed") } catch(e:Exception) { "Confirmation failed" }
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network Error during confirmation", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
