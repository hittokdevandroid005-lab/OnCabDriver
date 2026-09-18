package com.oncab.driver.Auth

import android.app.ProgressDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.widget.Toast
import com.oncab.driver.Activity.BaseActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.Register1LayoutBinding
import org.json.JSONException
import org.json.JSONObject

class Register1 : BaseActivity() {

    private lateinit var binding: Register1LayoutBinding
    private var progressDialog: ProgressDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = Register1LayoutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        progressDialog = ProgressDialog(this)

        binding.etMobileNumber.setOnEditorActionListener { _, _, _ -> true }
        
        // Strictly numeric restriction
        binding.etMobileNumber.inputType = InputType.TYPE_CLASS_NUMBER
        binding.etMobileNumber.keyListener = DigitsKeyListener.getInstance("0123456789")

        binding.signInBtn.setOnClickListener {
            if (binding.etMobileNumber.text.toString().isEmpty()) {
                Toast.makeText(this@Register1, "Enter Valid Number", Toast.LENGTH_SHORT).show()
            } else {
                progressDialog?.apply {
                    setTitle("onCab Driver")
                    setMessage("Please wait")
                    show()
                }
                uploadBitmap()
            }
        }
    }

    private fun uploadBitmap() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(
                    Urls.driverotp, mapOf("mobile" to binding.etMobileNumber.text.toString())
                )
                withContext(Dispatchers.Main) {
                    try {
                        val responseStr = response.body()?.string() ?: ""
                        val obj = JSONObject(responseStr)
                        val status = obj.getString("status")
                        val message = obj.getString("message")

                        if (status == "200") {
                            progressDialog?.dismiss()
                            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                            val dataObj = obj.getJSONObject("data")
                            val otp = dataObj.optString("otp", "")
                            val mobile = binding.etMobileNumber.text.toString().trim()

                            val intent = Intent(this@Register1, OtpVerificationActivity::class.java).apply {
                                putExtra("otp", otp)
                                putExtra("mobile", mobile)
                            }
                            startActivity(intent)
                            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                        } else {
                            progressDialog?.dismiss()
                            val targetIntent = Intent(this@Register1, com.oncab.driver.ui.booking.ActivityRiderSelection::class.java).apply {
                                putExtra("phone", binding.etMobileNumber.text.toString().trim())
                            }
                            showLoginStatusDialog(message, targetIntent)
                        }
                    } catch (e: JSONException) {
                        e.printStackTrace()
                        progressDialog?.dismiss()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    Toast.makeText(applicationContext, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showLoginStatusDialog(msg: String, targetIntent: Intent) {
        val layoutView = layoutInflater.inflate(R.layout.login_status_popup, null)
        val reg = layoutView.findViewById<androidx.appcompat.widget.AppCompatButton>(R.id.okButton)
        val tvHeader = layoutView.findViewById<android.widget.TextView>(R.id.headerText)
        tvHeader.text = msg

        val alertDialog = android.app.AlertDialog.Builder(this).apply {
            setView(layoutView)
        }.create().apply {
            setCanceledOnTouchOutside(false)
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            show()
        }

        reg.setOnClickListener {
            startActivity(targetIntent)
            finish()
            alertDialog.dismiss()
        }
    }
}



