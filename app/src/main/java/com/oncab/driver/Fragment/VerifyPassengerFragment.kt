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
import com.google.zxing.integration.android.IntentIntegrator
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.databinding.FragmentVerifyPassengerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class VerifyPassengerFragment : Fragment() {

    private var _binding: FragmentVerifyPassengerBinding? = null
    private val binding get() = _binding!!

    private var currentBookingId: String = ""
    private var activeTripId: String = ""
    private var activeAssignmentId: String = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentVerifyPassengerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        activeTripId = prefs.getString("active_trip_id", "") ?: ""
        activeAssignmentId = prefs.getString("assignment_id", "") ?: ""

        binding.cardScanner.setOnClickListener {
            startQrScanner()
        }

        binding.btnVerify.setOnClickListener {
            val pin = binding.etPin.text?.toString()?.trim() ?: ""
            if (pin.length < 4) {
                Toast.makeText(requireContext(), "Please enter valid 4-digit PIN", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            confirmBoarding(pin)
        }
    }

    private fun startQrScanner() {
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
                Toast.makeText(requireContext(), "Scan cancelled", Toast.LENGTH_SHORT).show()
            } else {
                handleScannedCode(result.contents)
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun handleScannedCode(code: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mutableMapOf<String, String>(
                    // send both keys to backend (some deployments expect 'code')
                    "boarding_pass_code" to code,
                    "code" to code
                )
                if (activeTripId.isNotEmpty()) params["trip_id"] = activeTripId
                if (activeAssignmentId.isNotEmpty()) params["assignment_id"] = activeAssignmentId

                val response = BusApiClient.apiService.scanBoardingPass(params = params)
                val responseStr = if (response.isSuccessful) response.body()?.string() ?: "" else response.errorBody()?.string() ?: ""

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val json = JSONObject(responseStr)
                        val data = json.optJSONObject("data")
                        currentBookingId = data?.optString("booking_id", "") ?: ""

                        val passengerName = data?.optString("passenger_name", "Passenger") ?: "Passenger"
                        val seats = data?.optJSONArray("seat_numbers")?.optString(0) ?: "Seat"

                        Toast.makeText(
                            requireContext(),
                            "Valid Ticket: $passengerName ($seats). Please enter 4-digit PIN.",
                            Toast.LENGTH_LONG
                        ).show()

                        binding.etPin.requestFocus()
                    } else {
                        val msg = parseErrorMessage(responseStr, "Invalid Boarding Pass")
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error scanning ticket", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun confirmBoarding(pin: String) {
        if (currentBookingId.isEmpty()) {
            Toast.makeText(requireContext(), "Please scan ticket QR code first", Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "booking_id" to currentBookingId,
                    "boarding_pin" to pin
                )

                val response = BusApiClient.apiService.confirmBoarding(params = params)
                val responseStr = if (response.isSuccessful) response.body()?.string() ?: "" else response.errorBody()?.string() ?: ""

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val json = JSONObject(responseStr)
                        val msg = json.optString("message", "Boarding Confirmed Successfully!")
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()

                        binding.etPin.text?.clear()
                        currentBookingId = ""
                    } else {
                        val msg = parseErrorMessage(responseStr, "Confirmation failed")
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error confirming boarding", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun parseErrorMessage(jsonStr: String, fallback: String): String {
        return try {
            JSONObject(jsonStr).optString("message", fallback)
        } catch (_: Exception) {
            fallback
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
