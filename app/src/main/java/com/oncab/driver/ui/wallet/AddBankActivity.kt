package com.oncab.driver.ui.wallet

import android.app.ProgressDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.oncab.driver.Network.ApiClient
import com.oncab.driver.databinding.ActivityAddBankBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

import com.oncab.driver.Activity.BaseActivity

class AddBankActivity : BaseActivity() {

    private lateinit var binding: ActivityAddBankBinding
    private lateinit var sharedPreferences: SharedPreferences
    private var isUpdating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddBankBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.backBtn.setOnClickListener { finish() }

        // Load existing bank details if any (usually from intent or local storage)
        val existingData = intent.getStringExtra("bank_data")
        val isEditMode = intent.getBooleanExtra("is_edit_mode", false)
        
        if (!existingData.isNullOrEmpty()) {
            isUpdating = true
            populateFields(existingData)
            
            // If we have data but admin hasn't approved edit yet, disable fields
            if (!isEditMode) {
                disableFields()
                binding.btnSave.visibility = View.GONE
                binding.tvAdminNote.visibility = View.VISIBLE
            }
        }

        binding.btnSave.setOnClickListener {
            validateAndSave()
        }
    }

    private fun disableFields() {
        binding.etHolder.isEnabled = false
        binding.etBank.isEnabled = false
        binding.etAccount.isEnabled = false
        binding.etConfirmAccount.isEnabled = false
        binding.etIfsc.isEnabled = false
        binding.etBranch.isEnabled = false
        binding.etUpi.isEnabled = false
    }

    private fun populateFields(jsonStr: String) {
        try {
            val obj = JSONObject(jsonStr)
            binding.etHolder.setText(obj.optString("account_holder_name", obj.optString("holder_name")))
            binding.etBank.setText(obj.optString("bank_name"))
            binding.etAccount.setText(obj.optString("account_number"))
            binding.etConfirmAccount.setText(obj.optString("account_number"))
            binding.etIfsc.setText(obj.optString("ifsc_code", obj.optString("ifsc")))
            binding.etBranch.setText(obj.optString("branch_name"))
            binding.etUpi.setText(obj.optString("upi_id"))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun validateAndSave() {
        val holder = binding.etHolder.text.toString().trim()
        val bank = binding.etBank.text.toString().trim()
        val account = binding.etAccount.text.toString().trim()
        val confirm = binding.etConfirmAccount.text.toString().trim()
        val ifsc = binding.etIfsc.text.toString().trim()
        val branch = binding.etBranch.text.toString().trim()
        val upi = binding.etUpi.text.toString().trim()
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""

        if (holder.isEmpty() || bank.isEmpty() || account.isEmpty() || ifsc.isEmpty() || branch.isEmpty()) {
            Toast.makeText(this, "Please fill all mandatory fields", Toast.LENGTH_SHORT).show()
            return
        }

        if (account != confirm) {
            Toast.makeText(this, "Account numbers do not match", Toast.LENGTH_SHORT).show()
            return
        }

        if (driverId.isEmpty()) return

        val progressDialog = ProgressDialog(this).apply {
            setMessage("Saving bank details...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Using the unified account details API as requested
                val response = com.oncab.driver.Network.ApiClient.apiService.addDriverAccountDetails(
                    driverId,
                    "Bank",
                    holder,
                    bank,
                    account,
                    ifsc,
                    branch,
                    upi.ifEmpty { null }
                )

                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    if (response.isSuccessful) {
                        val respStr = response.body()?.string() ?: ""
                        val json = JSONObject(respStr)
                        val status = json.optString("status")
                        if (status == "200") {
                            Toast.makeText(this@AddBankActivity, "Bank details saved successfully", Toast.LENGTH_SHORT).show()
                            finish()
                        } else {
                            val errorMsg = when (status) {
                                "400" -> "Invalid information provided. Please verify details."
                                "401" -> "Unauthorized access. Please login again."
                                else -> "Unable to save bank details. Please try later."
                            }
                            showAlert(errorMsg)
                        }
                    } else {
                        showAlert("Server Error: ${response.code()}")
                    }
                }
            } catch (ex: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    showAlert("Check your connection and try again.")
                }
            }
        }
    }
}
