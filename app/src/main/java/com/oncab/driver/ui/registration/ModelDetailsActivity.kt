package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Model.CarModel
import com.oncab.driver.Model.CompanyModel
import com.oncab.driver.Model.TypeModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityModelDetailsBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ModelDetailsActivity : BaseActivity() {

    private lateinit var binding: ActivityModelDetailsBinding

    private var isOtherCompanySelected = false
    private var isOtherModelSelected = false
    private var carId: String = ""
    private var engineType: String = ""

    private var companyName = ""
    private var companyId = ""

    private var typeName = ""
    private var typeId = "4"

    private var companyModel = ""
    private var modelId = ""

//    private var otherInput = ""
    private var companyOther = ""
    private var modelOther = ""
    private var carModels = ArrayList<CarModel>()
    private var companyModels = ArrayList<CompanyModel>()
    private var typeModels = ArrayList<TypeModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
//        enableEdgeToEdge()
        binding = ActivityModelDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)
//        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
//            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
//            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
//            insets
//        }

        carId = intent.getStringExtra("car_id")?.takeIf { it.isNotEmpty() }
            ?: getSharedPreferences("loginPref", MODE_PRIVATE).getString("car_id", "") ?: ""

        Log.e("CAR_ID", carId)

        // Pre-initialize typeId to selected vehicle_type_id as a safe default
        val sharedPrefs = getSharedPreferences("loginPref", MODE_PRIVATE)
        val vehicleTypeId = sharedPrefs.getString("vehicle_type_id", "4") ?: "4"
        typeId = vehicleTypeId

        // Hide irrelevant engine types for Bike (Type 1)
        if (vehicleTypeId == "1") {
            binding.rbDiesel.visibility = View.GONE
            binding.rbLPG.visibility = View.GONE
            binding.rbCNG.visibility = View.GONE
            // Default to Petrol for Bike
            binding.rbPetrol.isChecked = true
            engineType = binding.rbPetrol.text.toString()
        }

        binding.radioGrp.setOnCheckedChangeListener { _: RadioGroup?, checkedId: Int ->
            engineType = when (checkedId) {
                R.id.rbDiesel -> binding.rbDiesel.text.toString()
                R.id.rbPetrol -> binding.rbPetrol.text.toString()
                R.id.rbLPG -> binding.rbLPG.text.toString()
                R.id.rbCNG -> binding.rbCNG.text.toString()
                R.id.rbEV -> binding.rbEV.text.toString()
                else -> ""
            }
        }

        binding.nextFab.setOnClickListener {
            val sharedPrefs2 = getSharedPreferences("loginPref", MODE_PRIVATE)
            val vTypeId = sharedPrefs2.getString("vehicle_type_id", "4") ?: "4"

            if (companyId.isEmpty() || modelId.isEmpty() || engineType.isEmpty()) {
//                Toast.makeText(this, "Please fill all details", Toast.LENGTH_SHORT).show()
                showAlert("Please fill all details")
            } else if (vTypeId == "4" && (typeId == "4" || typeId.isEmpty() || typeName.isEmpty())) {
                // Car vehicle must have a sub-type selected (Mini, SUV, Sedan, etc.)
                showAlert("Please select a car type (Mini, SUV, etc.)")
            } else {
                uploadData()
            }
        }

        // Handle previousFab for back navigation
        binding.previousFab.setOnClickListener {
            onBackPressed()
        }

        // Initialize spinners
        setupSpinners()

        // Load data from backend
        getCompany()
        getType()
    }

    private fun setupSpinners() {
        // Initial setup for companies with "Select company" placeholder
        companyModels.clear()
        companyModels.add(CompanyModel("", "Select company"))
        val companyAdapter = PlaceholderSpinnerAdapter(this, android.R.layout.simple_spinner_item, companyModels)
        companyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spCarName.adapter = companyAdapter
        binding.etCarCompany.setText("Select company")
        binding.etCustomCompanyName.visibility = View.GONE

        // Initial setup for models with "Select model" placeholder
        carModels.clear()
        carModels.add(CarModel("", "Select model"))
        val modelAdapter = PlaceholderSpinnerAdapter(this, android.R.layout.simple_spinner_item, carModels)
        modelAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spCarModel.adapter = modelAdapter
        binding.etCarModel.setText("Select model")
        binding.etCustomModelName.visibility = View.GONE

        // Forward taps from parent layout & EditText to the spinner
        binding.constraintLayout2.setOnClickListener { binding.spCarName.performClick() }
        binding.etCarCompany.setOnClickListener { binding.spCarName.performClick() }
        binding.constraintLayout4.setOnClickListener { binding.spCarModel.performClick() }
        binding.etCarModel.setOnClickListener { binding.spCarModel.performClick() }


        binding.spCarName.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position >= 0 && position < companyModels.size) {
                    val selected = companyModels[position]
                    if (selected.id.isNullOrEmpty()) {
                        companyName = ""
                        companyId = ""
                        binding.etCarCompany.setText("Select company")
                        binding.etCarCompany.isEnabled = false
                        binding.etCarCompany.isFocusable = false
                        binding.etCustomCompanyName.visibility = View.GONE
                        companyOther = ""

                        // Reset models
                        carModels.clear()
                        carModels.add(CarModel("", "Select model"))
                        val resetModelAdapter = PlaceholderSpinnerAdapter(this@ModelDetailsActivity, android.R.layout.simple_spinner_item, carModels)
                        resetModelAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                        binding.spCarModel.adapter = resetModelAdapter
                        binding.etCarModel.setText("Select model")
                        binding.etCarModel.isEnabled = false
                        binding.etCarModel.isFocusable = false
                        binding.etCustomModelName.visibility = View.GONE
                        modelId = ""
                        companyModel = ""
                    } else {
                        companyName = selected.name ?: ""
                        companyId = selected.id ?: ""
                        binding.etCarCompany.setText(companyName)

                        if (companyName.equals("Other", ignoreCase = true)) {
                            // Show custom company input field
                            isOtherCompanySelected = true
                            binding.etCustomCompanyName.visibility = View.VISIBLE
                            binding.etCustomCompanyName.setText("")
                            binding.etCustomCompanyName.requestFocus()
                        } else {
                            // Hide custom company input field
                            isOtherCompanySelected = false
                            companyOther = ""
                            binding.etCarCompany.isEnabled = false
                            binding.etCarCompany.isFocusable = false
                            binding.etCustomCompanyName.visibility = View.GONE
                        }

                        // Fetch models for this company
                        getModel(companyId)
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.spCarModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position >= 0 && position < carModels.size) {
                    val selected = carModels[position]
                    if (selected.id.isNullOrEmpty()) {
                        companyModel = ""
                        modelId = ""
                        binding.etCarModel.setText("Select model")
                        binding.etCarModel.isEnabled = false
                        binding.etCarModel.isFocusable = false
                        binding.etCustomModelName.visibility = View.GONE
                        modelOther = ""
                    } else {
                        companyModel = selected.name ?: ""
                        modelId = selected.id ?: ""
                        binding.etCarModel.setText(companyModel)

                        if (companyModel.equals("Other", ignoreCase = true)) {
                            // Show custom model input field
                            isOtherModelSelected = true
                            binding.etCustomModelName.visibility = View.VISIBLE
                            binding.etCustomModelName.setText("")
                            binding.etCustomModelName.requestFocus()
                        } else {
                            // Hide custom model input field
                            isOtherModelSelected = false
                            modelOther = ""
                            binding.etCarModel.isEnabled = false
                            binding.etCarModel.isFocusable = false
                            binding.etCustomModelName.visibility = View.GONE
                        }
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun uploadData() {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val editor = sharedPreferences.edit()

        editor.putString("company_id", companyId)
        editor.putString("company_name", companyName)
        editor.putString("model_id", modelId)
        editor.putString("company_model", companyModel)
        editor.putString("engine_type", engineType)
        editor.putString("car_type_id", typeId)

        // For company: if Other is selected, read from the custom input field
        if (isOtherCompanySelected) {
            val customCompany = binding.etCustomCompanyName.text.toString().trim()
            if (customCompany.isEmpty()) {
                showAlert("Please enter a custom company name")
                return
            }
            companyOther = customCompany
            editor.putString("company_other", companyOther)
        } else {
            editor.remove("company_other")
        }

        // For model: if Other is selected, read from the custom input field
        if (isOtherModelSelected) {
            val customModel = binding.etCustomModelName.text.toString().trim()
            if (customModel.isEmpty()) {
                showAlert("Please enter a custom model name")
                return
            }
            modelOther = customModel
            editor.putString("company_model_other", modelOther)
        } else {
            editor.remove("company_model_other")
        }

        editor.apply()

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@ModelDetailsActivity, carId).toMutableMap()

        map["vehicle_type_id"] = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"

        if (isOtherCompanySelected) {
            map["company_other"] = companyOther
        } else {
            map.remove("company_other")
        }

        if (isOtherModelSelected) {
            map["company_model_other"] = modelOther
        } else {
            map.remove("company_model_other")
        }
        
        // Ensure backend sets user as driver and customer (Single Account Logic)
        map["is_driver"] = "1"
        map["is_customer"] = "1"

        Log.d("UPLOAD_DATA", map.toString())

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.carSignUp, map)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status") == "200") {
                                val objectData = obj.getJSONObject("data")
                                val returnedCarId = objectData.getString("car_id")
                                val prefsManager = com.oncab.driver.Classes.PrefsManager(this@ModelDetailsActivity)
                                prefsManager.carId = returnedCarId

                                val nextIntent = RegistrationFlowManager.getNextActivity(this@ModelDetailsActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", returnedCarId)
                                    startActivity(nextIntent)
                                } else {
//                                    Toast.makeText(this@ModelDetailsActivity, "Registration flow complete", Toast.LENGTH_SHORT).show()
                                    showAlert("Registration flow complete")

                                }
                            } else {
//                                Toast.makeText(this@ModelDetailsActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                                showAlert(obj.getString("message"))
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
//                        Toast.makeText(this@ModelDetailsActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                        showAlert("Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
//                    Toast.makeText(this@ModelDetailsActivity, "Error: $e", Toast.LENGTH_LONG).show()
                    showAlert("Error: ${e.message}")
                }
            }
        }
    }

    private fun getCompany() {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.getCompany, mapOf("vehicle_type_id" to vehicleTypeId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status").equals("200", ignoreCase = true)) {
                                val data = obj.getJSONArray("data")
                                companyModels.clear()
                                companyModels.add(CompanyModel("", "Select company"))
                                for (i in 0 until data.length()) {
                                    val inner = data.getJSONObject(i)
                                    companyModels.add(CompanyModel(inner.getString("id"), inner.getString("name")))
                                }
                                val adapter = PlaceholderSpinnerAdapter(this@ModelDetailsActivity, android.R.layout.simple_spinner_item, companyModels)
                                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                                binding.spCarName.adapter = adapter
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    } else {
                        Toast.makeText(this@ModelDetailsActivity, "Company Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ModelDetailsActivity, "Company Error: $e", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun getModel(cid: String) {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.model_type, mapOf("company_id" to cid, "vehicle_type_id" to vehicleTypeId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status").equals("200", ignoreCase = true)) {
                                val data = obj.getJSONArray("data")
                                carModels.clear()
                                carModels.add(CarModel("", "Select model"))
                                for (i in 0 until data.length()) {
                                    val inner = data.getJSONObject(i)
                                    carModels.add(CarModel(inner.getString("id"), inner.getString("name")))
                                }
                                val adapter = PlaceholderSpinnerAdapter(this@ModelDetailsActivity, android.R.layout.simple_spinner_item, carModels)
                                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                                binding.spCarModel.adapter = adapter

                                binding.etCarModel.setText("Select model")
                                modelId = ""
                                companyModel = ""
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    } else {
//                        Toast.makeText(this@ModelDetailsActivity, "Model Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                        showAlert("Model Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
//                    Toast.makeText(this@ModelDetailsActivity, "Model Error: $e", Toast.LENGTH_SHORT).show()
                    showAlert("Model Error: ${e.message}")
                }
            }
        }
    }

    override fun showAlert(message: String) {
        val view = layoutInflater.inflate(R.layout.dialog_message, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "OnCab Partner"
        tvMessage.text = message

        val dialog = android.app.AlertDialog.Builder(this)
            .setView(view)
            .create()

        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnOk.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()

        // Set the width to 85% of the screen width to provide space on sides
        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.85).toInt()
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun getType() {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"

        // Only fetch and show Car sub-types (Mini, Sedan, SUV, XUV, Premium) for Car (4).
        if (vehicleTypeId != "4") {
            // For non-car vehicles, hide the car type picker entirely
            binding.tvCarTypeHeader.visibility = View.GONE
            binding.clCarType.visibility = View.GONE
            return
        }

        // Show the car type picker UI
        binding.tvCarTypeHeader.visibility = View.VISIBLE
        binding.clCarType.visibility = View.VISIBLE

        // Setup initial placeholder
        typeModels.clear()
        typeModels.add(TypeModel("", "Select car type"))
        val initialAdapter = PlaceholderSpinnerAdapter(this, android.R.layout.simple_spinner_item, typeModels)
        initialAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spCarType.adapter = initialAdapter
        binding.etCarType.setText("Select car type")

        // Forward taps to spinner
        binding.clCarType.setOnClickListener { binding.spCarType.performClick() }
        binding.etCarType.setOnClickListener { binding.spCarType.performClick() }

        // Listen for selection
        binding.spCarType.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position >= 0 && position < typeModels.size) {
                    val selected = typeModels[position]
                    if (selected.id.isNullOrEmpty()) {
                        typeId = vehicleTypeId // fallback to base vehicle type
                        typeName = ""
                        binding.etCarType.setText("Select car type")
                    } else {
                        typeId = selected.id ?: vehicleTypeId
                        typeName = selected.name ?: ""
                        binding.etCarType.setText(typeName)
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Fetch car types from API
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.getcar_type, mapOf("vehicle_type_id" to vehicleTypeId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status").equals("200", ignoreCase = true)) {
                                val data = obj.getJSONArray("data")
                                typeModels.clear()
                                typeModels.add(TypeModel("", "Select car type"))
                                for (i in 0 until data.length()) {
                                    val inner = data.getJSONObject(i)
                                    typeModels.add(TypeModel(inner.getString("id"), inner.getString("name")))
                                }
                                val adapter = PlaceholderSpinnerAdapter(this@ModelDetailsActivity, android.R.layout.simple_spinner_item, typeModels)
                                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                                binding.spCarType.adapter = adapter
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            } catch (e: Exception) {
                // Fail silently, default was set
            }
        }
    }
}

private class PlaceholderSpinnerAdapter<T>(
    context: android.content.Context,
    resource: Int,
    objects: List<T>
) : ArrayAdapter<T>(context, resource, objects) {


    override fun getDropDownView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View {
        if (position == 0) {
            // Hide the placeholder row in the dropdown
            val hidden = android.view.View(context)
            hidden.visibility = android.view.View.GONE
            hidden.layoutParams = android.view.ViewGroup.LayoutParams(0, 0)
            return hidden
        }
        val tv = android.widget.TextView(context)
        tv.text = getItem(position).toString()
        tv.setTextColor(android.graphics.Color.parseColor("#111111"))
        tv.textSize = 16f
        val hPad = (16 * context.resources.displayMetrics.density).toInt()
        val vPad = (14 * context.resources.displayMetrics.density).toInt()
        tv.setPadding(hPad, vPad, hPad, vPad)
        tv.setBackgroundColor(android.graphics.Color.WHITE)
        tv.minHeight = (48 * context.resources.displayMetrics.density).toInt()
        tv.gravity = android.view.Gravity.CENTER_VERTICAL
        return tv
    }
}


