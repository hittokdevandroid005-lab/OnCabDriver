package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.google.android.gms.common.api.Status
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.android.libraries.places.widget.AutocompleteSupportFragment
import com.google.android.libraries.places.widget.listener.PlaceSelectionListener
import com.oncab.driver.Auth.LoginActivity
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityGarageAddressBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GarageAddressActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGarageAddressBinding
    private var lat: String? = null
    private var lng: String? = null
    private var address: String? = null
    private lateinit var placesClient: PlacesClient
    private var alertDialog: AlertDialog? = null
    private var builder: AlertDialog.Builder? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGarageAddressBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val apiKey = getString(R.string.api_key)
        if (!Places.isInitialized()) {
            Places.initialize(this, apiKey)
        }

        placesClient = Places.createClient(this)

        val autocompleteFragment = supportFragmentManager.findFragmentById(R.id.autocomplete_fragment1) as AutocompleteSupportFragment
        autocompleteFragment.setPlaceFields(listOf(Place.Field.ID, Place.Field.NAME, Place.Field.LAT_LNG, Place.Field.ADDRESS))
        autocompleteFragment.setCountry("IN") // Restrict search to India
        autocompleteFragment.setHint("Search garage address...")

        autocompleteFragment.setOnPlaceSelectedListener(object : PlaceSelectionListener {
            override fun onPlaceSelected(place: Place) {
                Log.d("PLACES_DEBUG", "Place Selected: ${place.name}, ${place.address}")
                binding.etGarageAddr.text = "${place.address}"
                lat = place.latLng?.latitude?.toString()
                lng = place.latLng?.longitude?.toString()
                address = place.address

                binding.addressLayout.visibility = android.view.View.VISIBLE
            }

            override fun onError(status: Status) {
                Log.e("PLACES_ERROR", "Autocomplete Error: ${status.statusMessage} | Code: ${status.statusCode}")
                Toast.makeText(this@GarageAddressActivity, "Search Error: ${status.statusMessage}", Toast.LENGTH_LONG).show()
            }
        })

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedAddress = sharedPreferences.getString("garage_address", "")

        if (!savedAddress.isNullOrEmpty() && savedAddress != "PENDING") {
            binding.etGarageAddr.text = savedAddress
            address = savedAddress
            binding.addressLayout.visibility = android.view.View.VISIBLE
        }

        binding.nextFab.setOnClickListener {
            if (binding.etGarageAddr.text.toString().isNotEmpty()) {
                uploadData()
            } else {
                Toast.makeText(this@GarageAddressActivity, "Pick a Garage address ", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openRegistrationCompleteDialog(layout: Int) {
        builder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        val okBtn = layoutView.findViewById<AppCompatButton>(R.id.okBtn2)
        builder?.setView(layoutView)
        alertDialog = builder?.create()
        alertDialog?.setCanceledOnTouchOutside(false)
        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog?.show()

        okBtn.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun uploadData() {
        val carId = intent.getStringExtra("car_id") ?: ""
        val garageAddressValue = address ?: ""

        getSharedPreferences("loginPref", MODE_PRIVATE).edit()
            .putString("garage_address", garageAddressValue)
            .apply()

        val map = mutableMapOf<String, String>().apply {
            putAll(com.oncab.driver.Classes.AppData.getVehicleParams(this@GarageAddressActivity, carId))
            put("garage_address", garageAddressValue)
            put("latitude", lat ?: "")
            put("longitude", lng ?: "")
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.carSignUp, map)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status") == "200") {
                                submitStep7(carId)
                            } else {
                                Toast.makeText(applicationContext, obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
                        Toast.makeText(applicationContext, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun submitStep7(carId: String) {
        val map = mutableMapOf<String, String>().apply {
            putAll(com.oncab.driver.Classes.AppData.getVehicleParams(this@GarageAddressActivity, carId))
            put("step", "7")
            put("status", "Pending")
            put("complete_status", "Complete")
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.carSignUp, map)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status") == "200") {
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@GarageAddressActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", carId)
                                    startActivity(nextIntent)
                                } else {
                                    openRegistrationCompleteDialog(R.layout.registration_complete_popup)
                                }
                            } else {
                                Toast.makeText(applicationContext, "Step 7 Error: " + obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
                        Toast.makeText(applicationContext, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}







