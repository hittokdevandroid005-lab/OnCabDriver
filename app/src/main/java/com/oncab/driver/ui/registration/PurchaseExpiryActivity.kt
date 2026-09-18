package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.text.format.DateFormat
import android.view.View
import android.widget.DatePicker
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityPurchaseExpiryBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Calendar
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class PurchaseExpiryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPurchaseExpiryBinding
    private var carid: String = ""

    // 1 = Fitness, 2 = Tax
    private var pickingImageType = 0
    private var bitmapFitness: Bitmap? = null
    private var bitmapTax: Bitmap? = null
    private var dialogBuilder: AlertDialog.Builder? = null
    private var alertDialog: AlertDialog? = null

    companion object {
        private const val PICK_IMAGE_REQUEST = 101
        private const val CAMERA_IMAGE_REQUEST = 102
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityPurchaseExpiryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        carid = intent.getStringExtra("car_id").toString()

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedPurchaseDate = sharedPreferences.getString("car_purchase_date", "")
        val savedFitnessExpiry = sharedPreferences.getString("car_fitness_expired", "")

        if (!savedPurchaseDate.isNullOrEmpty() && savedPurchaseDate != "1 Jan 2000" && savedPurchaseDate != "2000-01-01") {
            binding.purchaseDate.text = savedPurchaseDate
            binding.purchaseDate.visibility = View.VISIBLE
        }
        if (!savedFitnessExpiry.isNullOrEmpty() && savedFitnessExpiry != "1 Jan 2000" && savedFitnessExpiry != "2000-01-01") {
            binding.expiryDate.text = savedFitnessExpiry
            binding.expiryDate.visibility = View.VISIBLE
        }

        // Show skip button only for E-Rickshaw (vehicle type 2)
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"
        if (vehicleTypeId == "2") {
            binding.btnSkip.visibility = View.VISIBLE
            binding.btnSkip.setOnClickListener {
                val skipIntent = RegistrationFlowManager.skipActivity(this@PurchaseExpiryActivity)
                if (skipIntent != null) {
                    startActivity(skipIntent)
                }
            }
        }

        binding.nextFab.setOnClickListener {
            val hasPurchase = binding.purchaseDate.text.toString().trim().isNotEmpty()
            val hasFitnessExpiry = binding.expiryDate.text.toString().trim().isNotEmpty()

            if (!hasPurchase) {
//                Toast.makeText(this, "Please select Purchase Date", Toast.LENGTH_SHORT).show()
                showAlert("Please select Purchase Date")
                return@setOnClickListener
            }
            if (!hasFitnessExpiry) {
//                Toast.makeText(this, "Please select Fitness Expiry Date", Toast.LENGTH_SHORT).show()
                showAlert("Please select Fitness Expiry Date")
                return@setOnClickListener
            }
            if (bitmapFitness == null) {
//                Toast.makeText(this, "Please upload Car Fitness Image", Toast.LENGTH_SHORT).show()
                showAlert("Please upload Car Fitness Image")
                return@setOnClickListener
            }
            if (bitmapTax == null) {
//                Toast.makeText(this, "Please upload Road Tax Image", Toast.LENGTH_SHORT).show()
                showAlert("Please upload Road Tax Image")
                return@setOnClickListener
            }

            uploadBitmaps(bitmapFitness!!, bitmapTax!!)
        }

        binding.purchaseDateCard.setOnClickListener { purchaseDateDialog() }
        binding.expiryDateCard.setOnClickListener { expDatePickerDialog() }

        binding.constraintLayoutFitness.setOnClickListener {
            pickingImageType = 1
            openImagePickerDialog()
        }

        binding.constraintLayoutTax.setOnClickListener {
            pickingImageType = 2
            openImagePickerDialog()
        }

        binding.fitnessImage.setOnClickListener {
            pickingImageType = 1
            openImagePickerDialog()
        }

        binding.taxImage.setOnClickListener {
            pickingImageType = 2
            openImagePickerDialog()
        }
    }

    private fun openImagePickerDialog() {
        val dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(R.layout.image_picker_popup, null)
        dialogBuilder.setView(layoutView)

        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        camera.setOnClickListener {
            startActivityForResult(Intent(MediaStore.ACTION_IMAGE_CAPTURE), CAMERA_IMAGE_REQUEST)
            alertDialog?.dismiss()
        }
        gallery.setOnClickListener {
            val intent = Intent(Intent.ACTION_PICK).apply { type = "image/*" }
            startActivityForResult(intent, PICK_IMAGE_REQUEST)
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder.create().apply {
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setCanceledOnTouchOutside(false)
            show()
        }
    }

    private fun purchaseDateDialog() {
        val cal = Calendar.getInstance()
        val dialog = DatePickerDialog(this, { _: DatePicker, y: Int, m: Int, d: Int ->
            val selectedDate = Calendar.getInstance()
            selectedDate.set(y, m, d)
            if (selectedDate.after(Calendar.getInstance())) {
//                Toast.makeText(this, "Purchase date cannot be in the future", Toast.LENGTH_SHORT).show()
                showAlert("Purchase date cannot be in the future")
            } else {
                binding.purchaseDate.visibility = View.VISIBLE
                binding.purchaseDate.text = DateFormat.format("d MMM yyyy", selectedDate)
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DATE))
        dialog.datePicker.maxDate = System.currentTimeMillis()
        dialog.show()
    }

    private fun expDatePickerDialog() {
        val cal = Calendar.getInstance()
        val dialog = DatePickerDialog(this, { _: DatePicker, y: Int, m: Int, d: Int ->
            val selectedDate = Calendar.getInstance()
            selectedDate.set(y, m, d)
            if (selectedDate.before(Calendar.getInstance())) {
                showAlert("Expiry date must be in the future")
            } else {
                binding.expiryDate.visibility = View.VISIBLE
                binding.expiryDate.text = DateFormat.format("d MMM yyyy", selectedDate)
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DATE))
        dialog.datePicker.minDate = System.currentTimeMillis() - 1000
        dialog.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK && data != null) {
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    val uri = data.data
                    if (uri != null) {
                        try {
                            val bmp = ImageCompressor.handleSamplingAndRotation(this, uri)
                            startDialog(R.layout.file_uploaded_popup)
                            bmp?.let { setImageForSelectedType(it) }
                        } catch (e: IOException) {
                            e.printStackTrace()
                        }
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    startDialog(R.layout.file_uploaded_popup)
                    val bmp = data.extras?.get("data") as? Bitmap
                    if (bmp != null) setImageForSelectedType(bmp)
                }
            }
        }
    }

    private fun showAlert(message: String) {
        AlertDialog.Builder(this)
            .setIcon(R.drawable.cab_logo)
            .setTitle("OnCab Driver")
            .setMessage(message)
            .setPositiveButton("OK") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun startDialog(layout: Int) {
        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder!!.setView(layoutView)
        val ok = layoutView.findViewById<AppCompatButton>(R.id.ok)
        ok.setOnClickListener {
            alertDialog!!.dismiss()
        }
        alertDialog = dialogBuilder!!.create()
        alertDialog!!.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog!!.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog!!.setCanceledOnTouchOutside(false)
        alertDialog!!.show()
    }

    private fun setImageForSelectedType(bmp: Bitmap) {
        if (pickingImageType == 1) {
            bitmapFitness = bmp
            binding.fitnessImage.setImageBitmap(bmp)
            binding.checkFitness.visibility = View.VISIBLE
            binding.constraintLayoutFitness.visibility = View.GONE
        } else if (pickingImageType == 2) {
            bitmapTax = bmp
            binding.taxImage.setImageBitmap(bmp)
            binding.checkTax.visibility = View.VISIBLE
            binding.constraintLayoutTax.visibility = View.GONE
        }
    }

    private fun uploadBitmaps(fitnessBitmap: Bitmap, taxBitmap: Bitmap) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val ts = System.currentTimeMillis()

        val fitBytes = ImageCompressor.compressBitmap(fitnessBitmap)
        builder.addFormDataPart("car_fitness_img", "${ts}_fit.jpg", fitBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val taxBytes = ImageCompressor.compressBitmap(taxBitmap)
        builder.addFormDataPart("tax_img", "${ts}_tax.jpg", taxBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val purchaseDate = binding.purchaseDate.text.toString().trim()
        val fitnessExpiry = binding.expiryDate.text.toString().trim()
        getSharedPreferences("loginPref", MODE_PRIVATE).edit()
            .putString("car_purchase_date", purchaseDate)
            .putString("car_fitness_expired", fitnessExpiry)
            .apply()

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@PurchaseExpiryActivity, carid).toMutableMap()
        map["car_purchase_date"] = purchaseDate
        map["car_fitness_expired"] = fitnessExpiry
        for ((key, value) in map) { builder.addFormDataPart(key, value) }

        val requestBody = builder.build()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.carSignUp, requestBody)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status") == "200") {
                                val objectData = obj.getJSONObject("data")
                                val carId = objectData.getString("car_id")
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@PurchaseExpiryActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", carId)
                                    startActivity(nextIntent)
                                }
                            } else {
//                                Toast.makeText(this@PurchaseExpiryActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                                showAlert(obj.getString("message"))
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
//                        Toast.makeText(this@PurchaseExpiryActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                        showAlert("Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
//                    Toast.makeText(this@PurchaseExpiryActivity, "Error: $e", Toast.LENGTH_LONG).show()
                    showAlert("Error: ${e.message}")
                }
            }
        }
    }

    private fun getFileDataFromDrawable(bitmap: Bitmap): ByteArray {
        val bos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 80, bos)
        return bos.toByteArray()
    }
}







