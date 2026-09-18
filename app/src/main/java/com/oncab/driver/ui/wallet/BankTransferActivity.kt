package com.oncab.driver.ui.wallet

import android.content.Intent
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.oncab.driver.Adapter.BankTransferAdapter
import com.oncab.driver.Model.BankTransferModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityBankTransferBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class BankTransferActivity : BaseActivity() {

    private lateinit var binding: ActivityBankTransferBinding
    private lateinit var sharedPreferences: SharedPreferences
    private var adapter: BankTransferAdapter? = null
    private val transferList = mutableListOf<BankTransferModel>()
    
    private var currentMonth: String? = null
    private var currentStatus: String? = null
    
    private var currentEditStatus: String? = null
    private var bankData: JSONObject? = null
    
    private var earningBalance: Double = 0.0
    private var referralBalance: Double = 0.0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBankTransferBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.backBtn.setOnClickListener { finish() }

        binding.layoutSelectBank.setOnClickListener {
            handleBankAction()
        }

        binding.btnRequestEdit.setOnClickListener {
            processEditLogic()
        }

        binding.btnTransfer.setOnClickListener {
            initiateWithdrawal()
        }

        setupRecyclerView()
        setupSpinners()
        fetchWalletBalance()
        fetchTransferHistory()
    }

    override fun onResume() {
        super.onResume()
        fetchBankDetails()
    }

    private fun handleBankAction() {
        // Robust check: Ensure bankData exists AND has at least an account number
        val hasBankData = bankData != null && !bankData!!.optString("account_number").isNullOrEmpty()
        
        if (!hasBankData) {
            // No bank account yet, open Add Activity to fill up
            startActivity(Intent(this, AddBankActivity::class.java))
        } else if (currentEditStatus == "Edit Approved") {
            // If edit is approved, go directly to AddBankActivity to fill up new data
            val intent = Intent(this, AddBankActivity::class.java)
            intent.putExtra("bank_data", bankData.toString())
            intent.putExtra("is_edit_mode", true)
            startActivity(intent)
        } else {
            // Account exists and not in approved-edit state, show details for viewing
            showBankDetailsBottomSheet()
        }
    }

    private fun showBankDetailsBottomSheet() {
        val data = bankData ?: return
        val dialog = BottomSheetDialog(this, R.style.BottomSheetDialogTheme)
        val view = layoutInflater.inflate(R.layout.dialog_bank_details_bottom_sheet, null)
        dialog.setContentView(view)

        // Find individual item containers
        val itemHolder = view.findViewById<View>(R.id.itemHolder)
        val itemBank = view.findViewById<View>(R.id.itemBank)
        val itemAccount = view.findViewById<View>(R.id.itemAccount)
        val itemIfsc = view.findViewById<View>(R.id.itemIfsc)
        val itemBranch = view.findViewById<View>(R.id.itemBranch)
        val itemUpi = view.findViewById<View>(R.id.itemUpi)
        
        val btnEditAction = view.findViewById<androidx.appcompat.widget.AppCompatButton>(R.id.btnEdit)

        // Populate fields using a helper to avoid repetitive lookups
        fun setupItem(container: View, label: String, value: String) {
            container.findViewById<TextView>(R.id.tvLabel).text = label
            container.findViewById<TextView>(R.id.tvValue).text = value
        }

        setupItem(itemHolder, "Account Holder Name", data.optString("account_holder_name", data.optString("holder_name", "N/A")))
        setupItem(itemBank, "Bank Name", data.optString("bank_name", "N/A"))
        setupItem(itemAccount, "Account Number", data.optString("account_number", "N/A"))
        setupItem(itemIfsc, "IFSC Code", data.optString("ifsc_code", data.optString("ifsc", "N/A")))
        setupItem(itemBranch, "Branch Name", data.optString("branch_name", "N/A"))
        
        val upi = data.optString("upi_id", "")
        if (upi.isEmpty() || upi == "null") {
            itemUpi.visibility = View.GONE
        } else {
            setupItem(itemUpi, "UPI ID (Optional)", upi)
        }

        // Set Button text and visibility based on status
        when (currentEditStatus) {
            "Edit Requested" -> {
                btnEditAction.text = "Edit Pending Approval"
                btnEditAction.isEnabled = false
                btnEditAction.alpha = 0.6f
            }
            "Edit Approved" -> {
                btnEditAction.text = "Edit Now"
                btnEditAction.isEnabled = true
                btnEditAction.alpha = 1.0f
            }
            "Details Pending" -> {
                btnEditAction.text = "Verification Pending"
                btnEditAction.isEnabled = false
                btnEditAction.alpha = 0.6f
            }
            else -> {
                btnEditAction.text = "Request Edit"
                btnEditAction.isEnabled = true
                btnEditAction.alpha = 1.0f
            }
        }

        btnEditAction.setOnClickListener {
            dialog.dismiss()
            processEditLogic()
        }

        dialog.show()
    }

    private fun processEditLogic() {
        when (currentEditStatus) {
            null, "" -> {
                if (bankData == null) {
                    startActivity(Intent(this, AddBankActivity::class.java))
                } else {
                    showRequestEditDialog()
                }
            }
            "Edit Requested" -> {
                showAlert("Your account edit request has been sent to admin. Please wait for approval.")
            }
            "Edit Approved" -> {
                val intent = Intent(this, AddBankActivity::class.java)
                intent.putExtra("bank_data", bankData.toString())
                intent.putExtra("is_edit_mode", true)
                startActivity(intent)
            }
            "Details Pending" -> {
                showAlert("Your updated account details are waiting for admin approval.")
            }
        }
    }

    private fun showRequestEditDialog() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Request Edit")
            .setMessage("To change your bank details, you need to send a request to admin. Do you want to proceed?")
            .setPositiveButton("Yes") { _, _ -> requestAccountEdit() }
            .setNegativeButton("No", null)
            .show()
    }

    private fun requestAccountEdit() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val progress = android.app.ProgressDialog(this).apply { setMessage("Sending request..."); show() }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.requestDriverAccountEdit, mapOf("user_id" to driverId))
                withContext(Dispatchers.Main) {
                    progress.dismiss()
                    if (response.isSuccessful) {
                        val json = JSONObject(response.body()?.string() ?: "")
                        if (json.optString("status") == "200") {
                            Toast.makeText(this@BankTransferActivity, json.optString("message"), Toast.LENGTH_LONG).show()
                            fetchBankDetails()
                        } else {
                            showAlert(json.optString("message", "Failed to send request"))
                        }
                    } else {
                        showAlert("Server Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { progress.dismiss(); showAlert("Network error") }
            }
        }
    }

    private fun initiateWithdrawal() {
        val amountStr = binding.etTransferAmount.text.toString().trim()
        if (amountStr.isEmpty()) {
            Toast.makeText(this, "Please enter amount to transfer", Toast.LENGTH_SHORT).show()
            return
        }

        if (bankData == null) {
            Toast.makeText(this, "Please add a bank account first", Toast.LENGTH_SHORT).show()
            return
        }

        val type = if (binding.spinnerWithdrawalType.selectedItemPosition == 0) "non_referral" else "referral"

        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val progress = android.app.ProgressDialog(this).apply { setMessage("Processing withdrawal..."); show() }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Using selected type (referral or non_referral)
                val response = com.oncab.driver.Network.ApiClient.apiService.walletWithdrawal(driverId, amountStr, type)
                withContext(Dispatchers.Main) {
                    progress.dismiss()
                    if (response.isSuccessful) {
                        val json = JSONObject(response.body()?.string() ?: "")
                        if (json.optString("status") == "200") {
                            binding.etTransferAmount.setText("")
                            Toast.makeText(this@BankTransferActivity, json.optString("message", "Withdrawal request initiated"), Toast.LENGTH_LONG).show()
                            fetchWalletBalance()
                            fetchTransferHistory()
                        } else {
                            showAlert(json.optString("message", "Unable to process request"))
                        }
                    } else {
                        showAlert("Server Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { progress.dismiss(); showAlert("Check your internet connection") }
            }
        }
    }

    private fun fetchBankDetails() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.getDriverAccountDetails, mapOf("user_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        val jsonObject = JSONObject(responseStr)
                        if (jsonObject.optString("status") == "200") {
                            val data = jsonObject.optJSONObject("data")
                            // Check if data is null or empty object
                            if (data == null || data.length() == 0 || data.optString("account_number").isEmpty()) {
                                bankData = null
                                binding.tvSelectedBank.text = "Click to Add Bank Account"
                                currentEditStatus = null
                                binding.btnRequestEdit.visibility = View.GONE
                            } else {
                                bankData = data
                                val bankName = data.optString("bank_name", "")
                                val accNum = data.optString("account_number", "")
                                currentEditStatus = data.optString("edit_status", "").takeIf { it != "null" && it.isNotEmpty() }
                                
                                val last4 = if (accNum.length > 4) accNum.takeLast(4) else accNum
                                binding.tvSelectedBank.text = "$bankName (****$last4)"
                                
                                // Handle visual indicator for Edit Status
                                when (currentEditStatus) {
                                    "Edit Requested" -> {
                                        binding.tvBankStatus.visibility = View.VISIBLE
                                        binding.tvBankStatus.text = "Edit Pending Admin Approval"
                                        binding.tvBankStatus.setTextColor(ContextCompat.getColor(this@BankTransferActivity, R.color.blue))
                                        binding.btnRequestEdit.visibility = View.GONE
                                    }
                                    "Edit Approved" -> {
                                        binding.tvBankStatus.visibility = View.VISIBLE
                                        binding.tvBankStatus.text = "Approval Received"
                                        binding.tvBankStatus.setTextColor(ContextCompat.getColor(this@BankTransferActivity, R.color.green))
                                        binding.btnRequestEdit.visibility = View.VISIBLE
                                        binding.btnRequestEdit.text = "Edit Now"
                                    }
                                    "Details Pending" -> {
                                        binding.tvBankStatus.visibility = View.VISIBLE
                                        binding.tvBankStatus.text = "Details Pending Verification"
                                        binding.tvBankStatus.setTextColor(ContextCompat.getColor(this@BankTransferActivity, R.color.yellow))
                                        binding.btnRequestEdit.visibility = View.GONE
                                    }
                                    else -> {
                                        binding.tvBankStatus.visibility = View.GONE
                                        binding.btnRequestEdit.visibility = View.VISIBLE
                                        binding.btnRequestEdit.text = "Request Edit"
                                    }
                                }
                            }
                        } else {
                            bankData = null
                            binding.tvSelectedBank.text = "Click to Add Bank Account"
                            currentEditStatus = null
                            binding.btnRequestEdit.visibility = View.GONE
                        }
                    }
                }
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }

    private fun setupRecyclerView() {
        binding.recycler.layoutManager = LinearLayoutManager(this)
    }

    private fun setupSpinners() {
        // Withdrawal Type Spinner (Earning / Reward)
        val withdrawalTypes = arrayOf("Wallet / Earning (non_referral)", "Reward / Referral (referral)")
        val typeAdapter = object : ArrayAdapter<String>(this, R.layout.spinner_item, withdrawalTypes) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(resources.getColor(R.color.black, null))
                return v
            }
        }
        typeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerWithdrawalType.adapter = typeAdapter
        
        binding.spinnerWithdrawalType.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                // Removed auto-fill logic as requested
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Month Spinner
        val months = arrayOf("Month (All)", "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val monthAdapter = object : ArrayAdapter<String>(this, R.layout.spinner_item, months) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(resources.getColor(R.color.grey, null))
                return v
            }
        }
        monthAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.selectMonthSpinner.adapter = monthAdapter

        binding.selectMonthSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentMonth = if (position == 0) null else months[position]
                adapter?.filter(currentMonth, currentStatus)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Status Spinner
        val statuses = arrayOf("Filter (All)", "Pending", "Success", "Failed")
        val statusAdapter = object : ArrayAdapter<String>(this, R.layout.spinner_item, statuses) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(resources.getColor(R.color.grey, null))
                return v
            }
        }
        statusAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.FilterSpinner.adapter = statusAdapter

        binding.FilterSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentStatus = if (position == 0) null else statuses[position]
                adapter?.filter(currentMonth, currentStatus)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun fetchTransferHistory() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Using the new withdrawalHistory API
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.withdrawalHistory, mapOf("user_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        val jsonObject = JSONObject(responseStr)
                        if (jsonObject.optString("status") == "200") {
                            val jsonArray = jsonObject.optJSONArray("data")
                            transferList.clear()
                            if (jsonArray != null) {
                                for (i in 0 until jsonArray.length()) {
                                    val obj = jsonArray.getJSONObject(i)
                                    
                                    val id = obj.optString("withdrawal_id")
                                    val amount = obj.optString("withdrawal_amount")
                                    val fullDate = obj.optString("withdrawal_created_at")
                                    
                                    // Parse Date and Time from full timestamp (e.g. 2026-08-13 18:41:05)
                                    val dateParts = fullDate.split(" ")
                                    val dateOnly = dateParts.getOrNull(0) ?: fullDate
                                    val timeOnly = dateParts.getOrNull(1) ?: ""

                                    if (id.isEmpty() || id == "0" || id == "null") continue

                                    transferList.add(BankTransferModel(
                                        id,
                                        amount,
                                        dateOnly,
                                        timeOnly,
                                        obj.optString("withdrawal_status"),
                                        obj.optString("payment_mode", "Bank"),
                                        obj.optString("remarks", "Withdrawal Request"),
                                        obj.optString("reference_id")
                                    ))
                                }
                            }

                            if (transferList.isEmpty()) {
                                binding.emptyState.visibility = View.VISIBLE
                                binding.recycler.visibility = View.GONE
                            } else {
                                binding.emptyState.visibility = View.GONE
                                binding.recycler.visibility = View.VISIBLE
                                adapter = BankTransferAdapter(transferList)
                                binding.recycler.adapter = adapter
                                adapter?.filter(currentMonth, currentStatus)
                            }
                        }
                    } else {
                        showAlert("Unable to load transfer history.")
                    }
                }
            } catch (ex: Exception) {
                withContext(Dispatchers.Main) {
                    showAlert("Check your internet connection.")
                }
            }
        }
    }

    private fun fetchWalletBalance() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Use the driverprofile API to get both wallet_balance and total_earning_in_app
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverprofile, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        val jsonObject = JSONObject(responseStr)
                        if (jsonObject.optString("status") == "200") {
                            val data = jsonObject.optJSONObject("data")
                            if (data != null) {
                                val balanceStr = data.optString("wallet_balance", "0")
                                val rewardsStr = data.optString("total_earning_in_app", "0")
                                
                                earningBalance = balanceStr.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
                                referralBalance = rewardsStr.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
                                val total = earningBalance + referralBalance

                                binding.walletBalanceTv.text = "₹ ${total.toInt()}.00"
                            }
                        }
                    }
                }
            } catch (ex: Exception) {
                // Silently handle balance update errors
            }
        }
    }
}



