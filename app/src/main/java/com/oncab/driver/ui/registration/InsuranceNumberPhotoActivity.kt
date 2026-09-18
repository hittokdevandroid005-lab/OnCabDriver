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
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.format.DateFormat
import android.view.View
import android.widget.DatePicker
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.text.InputFilter
import android.text.Spanned
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityInsuranceNumberPhotoBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Calendar
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.collections.HashMap
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class InsuranceNumberPhotoActivity : BaseActivity() {

    private lateinit var binding: ActivityInsuranceNumberPhotoBinding

    private var dialogBuilder: AlertDialog.Builder? = null
    private var alertDialog: AlertDialog? = null

    private val PICK_IMAGE_REQUEST = 101
    private val CAMERA_IMAGE_REQUEST = 102

    private var carid: String = ""

    // 1 for Insurance, 2 for Pollution
    private var pickingImageType = 0
    private var pickingDateType = 0

    private var bitmapIns: Bitmap? = null
    private var bitmapPol: Bitmap? = null
    private var insPath: String? = null
    private var polPath: String? = null
    private var filePath: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

//        enableEdgeToEdge()

        binding = ActivityInsuranceNumberPhotoBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            pickingImageType = savedInstanceState.getInt("pickingImageType")
            pickingDateType = savedInstanceState.getInt("pickingDateType")
            insPath = savedInstanceState.getString("insPath")
            polPath = savedInstanceState.getString("polPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")

            restoreBitmaps()
        }

//        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
//            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
//            v.setPadding(
//                systemBars.left,
//                systemBars.top,
//                systemBars.right,
//                systemBars.bottom
//            )
//            insets
//        }

        carid = intent.getStringExtra("car_id").toString()

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedInsNo = sharedPreferences.getString("insurance_number", "")
        val savedExpDate = sharedPreferences.getString("car_expired_date", "")
        val savedPolExpDate = sharedPreferences.getString("pollution_expired_date", "")

        if (!savedInsNo.isNullOrEmpty() && savedInsNo != "PENDING") {
            binding.etInsNo.setText(savedInsNo)
        }
        if (!savedExpDate.isNullOrEmpty() && savedExpDate != "1 Jan 2000" && savedExpDate != "2000-01-01") {
            binding.expiryDate.text = savedExpDate
            binding.expiryDate.visibility = View.VISIBLE
        }
        if (!savedPolExpDate.isNullOrEmpty() && savedPolExpDate != "1 Jan 2000" && savedPolExpDate != "2000-01-01") {
            binding.expiryDatePollution.text = savedPolExpDate
            binding.expiryDatePollution.visibility = View.VISIBLE
        }

        // Show skip button only for E-Rickshaw (vehicle type 2)
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"
        if (vehicleTypeId == "2") {
            binding.btnSkip.visibility = View.VISIBLE
            binding.btnSkip.setOnClickListener {
                val skipIntent = RegistrationFlowManager.skipActivity(this@InsuranceNumberPhotoActivity)
                if (skipIntent != null) {
                    startActivity(skipIntent)
                }
            }
        }

        // 1. Input Restrictions & Cleaning (UX-First)
        val insuranceFilter = object : InputFilter {
            override fun filter(source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int): CharSequence? {
                val filtered = StringBuilder()
                for (i in start until end) {
                    val char = source[i]
                    // Strict Alphanumeric Only: Strip spaces, hyphens, slashes, etc.
                    if (Character.isLetterOrDigit(char)) {
                        // Format on the Fly: Automatically convert to UPPERCASE
                        filtered.append(Character.toUpperCase(char))
                    }
                }

                // Return cleaned string if any non-alphanumeric or lowercase characters were detected
                return if (filtered.length == (end - start)) {
                    if (filtered.toString() == source.subSequence(start, end).toString()) null
                    else filtered.toString()
                } else {
                    filtered.toString()
                }
            }
        }
        binding.etInsNo.filters = arrayOf(insuranceFilter, InputFilter.LengthFilter(25))

        // 3. Error Handling & UI Feedback (onBlur)
        binding.etInsNo.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.etInsNo.hint = ""
                binding.etInsNo.error = null // Clear error when they start typing
            } else {
                binding.etInsNo.hint = "Enter Insurance Number"
                validateInsuranceNumber(binding.etInsNo.text.toString().trim(), false)
            }
        }

        binding.nextFab.setOnClickListener {
            val insNo = binding.etInsNo.text.toString().trim()
            if (!validateInsuranceNumber(insNo, true)) return@setOnClickListener

            val expIns = binding.expiryDate.text.toString().trim()
            val expPol = binding.expiryDatePollution.text.toString().trim()

            if (expIns.isEmpty() || expIns == "Select Insurance Expiry Date") {
//                Toast.makeText(this, "Please select Insurance Expiry Date", Toast.LENGTH_SHORT).show()
                showAlert("Please select Insurance Expiry Date")
                return@setOnClickListener
            }
            if (bitmapIns == null) {
//                Toast.makeText(this, "Please upload Insurance Image", Toast.LENGTH_SHORT).show()
                showAlert("Please upload Insurance Image")
                return@setOnClickListener
            }
            if (expPol.isEmpty() || expPol == "Select PUC Expiry Date") {
                showAlert("Please select PUC Expiry Date")
                return@setOnClickListener
            }
            if (bitmapPol == null) {
//                Toast.makeText(this, "Please upload PUC Image", Toast.LENGTH_SHORT).show()
                showAlert("Please upload PUC Image")
                return@setOnClickListener
            }

            uploadBitmaps(bitmapIns!!, bitmapPol!!)
        }

        binding.cardInsurance.setOnClickListener {
            pickingImageType = 1
            openDialog(R.layout.image_picker_popup)
        }

        binding.cardPollution.setOnClickListener {
            pickingImageType = 2
            openDialog(R.layout.image_picker_popup)
        }

        binding.expiryDateCard.setOnClickListener {
            pickingDateType = 1
            expDatePickerDialog()
        }

        binding.expiryDateCardPollution.setOnClickListener {
            pickingDateType = 2
            expDatePickerDialog()
        }
    }

    private fun validateInsuranceNumber(input: String, showAlert: Boolean): Boolean {
        // Regex Filter: ^[A-Z0-9]{8,25}$
        val insuranceRegex = "^[A-Z0-9]{8,25}$".toRegex()

        if (input.isEmpty()) {
            if (showAlert) {
                binding.etInsNo.error = "Enter Insurance Number"
                binding.etInsNo.requestFocus()
            }
            return false
        }

        if (!input.matches(insuranceRegex)) {
            binding.etInsNo.error = "Please enter a valid policy number (8-25 characters, letters and numbers only, no spaces or symbols)."
            if (showAlert) binding.etInsNo.requestFocus()
            return false
        }

        binding.etInsNo.error = null
        return true
    }

    private fun openDialog(layout: Int) {
        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder!!.setView(layoutView)

        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        camera.setOnClickListener {
            pickByCamera()
            alertDialog!!.dismiss()
        }

        gallery.setOnClickListener {
            pickFromGallery()
            alertDialog!!.dismiss()
        }

        alertDialog = dialogBuilder!!.create()
        alertDialog!!.window!!.attributes.windowAnimations = R.style.DialogAnimation
        alertDialog!!.window!!.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog!!.setCanceledOnTouchOutside(false)
        alertDialog!!.show()
    }

    private fun restoreBitmaps() {
        insPath?.let {
            val uri = Uri.parse(it)
            bitmapIns = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.carInsuranceImage.setImageBitmap(bitmapIns)
            binding.carInsuranceImage.visibility = View.VISIBLE
            binding.insPlaceholder.visibility = View.GONE
        }
        polPath?.let {
            val uri = Uri.parse(it)
            bitmapPol = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.pollutionImage.setImageBitmap(bitmapPol)
            binding.pollutionImage.visibility = View.VISIBLE
            binding.pucPlaceholder.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pickingImageType", pickingImageType)
        outState.putInt("pickingDateType", pickingDateType)
        outState.putString("insPath", insPath)
        outState.putString("polPath", polPath)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        pickingImageType = savedInstanceState.getInt("pickingImageType")
        pickingDateType = savedInstanceState.getInt("pickingDateType")
        ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")
    }

    private fun pickByCamera() {
        val photoFile: File? = try {
            ImageCompressor.createImageFile(this)
        } catch (ex: IOException) {
            null
        }
        photoFile?.also {
            val photoURI: Uri = ImageCompressor.getUriForFile(this, it)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, photoURI)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            startActivityForResult(intent, CAMERA_IMAGE_REQUEST)
        }
    }

    override fun showAlert(message: String) {
        AlertDialog.Builder(this)
            .setIcon(R.drawable.cab_logo)
            .setTitle("OnCab Driver")
            .setMessage(message)
            .setPositiveButton("OK") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun pickFromGallery() {
        val intent = Intent(Intent.ACTION_PICK)
        intent.type = "image/*"
        startActivityForResult(intent, PICK_IMAGE_REQUEST)
    }

    private fun expDatePickerDialog() {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH)
        val date = calendar.get(Calendar.DATE)

        val datePickerDialog = DatePickerDialog(
            this,
            { _: DatePicker?, y: Int, m: Int, d: Int ->
                val selectedDate = Calendar.getInstance()
                selectedDate.set(Calendar.YEAR, y)
                selectedDate.set(Calendar.MONTH, m)
                selectedDate.set(Calendar.DATE, d)

                if (selectedDate.before(Calendar.getInstance())) {
                    showExpiredDocDialog()
                } else {
                    val charSequence = DateFormat.format("d MMM yyyy", selectedDate)

                    if (pickingDateType == 1) {
                        binding.expiryDate.text = charSequence
                        binding.expiryDate.setTextColor(Color.parseColor("#111111"))
                    } else if (pickingDateType == 2) {
                        binding.expiryDatePollution.text = charSequence
                        binding.expiryDatePollution.setTextColor(Color.parseColor("#111111"))
                    }
                }
            },
            year,
            month,
            date
        )
        // Disable past dates
        datePickerDialog.datePicker.minDate = System.currentTimeMillis()
        datePickerDialog.show()
    }

    private fun showExpiredDocDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Document Expired")
        builder.setMessage("Sorry, you cannot register with an expired document. Please provide a valid, non-expired insurance/PUC.")
        builder.setIcon(R.drawable.warning)
        builder.setPositiveButton("OK") { dialog, _ -> dialog.dismiss() }
        builder.create().show()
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
        alertDialog!!.window!!.attributes.windowAnimations = R.style.DialogAnimation
        alertDialog!!.window!!.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog!!.setCanceledOnTouchOutside(false)
        alertDialog!!.show()
    }

    private fun getPath(contentUri: Uri): String? {
        var res: String? = null
        val proj = arrayOf(MediaStore.Images.Media.DATA)
        val cursor: Cursor? = contentResolver.query(contentUri, proj, "", null, "")

        if (cursor != null && cursor.moveToFirst()) {
            val columnIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
            res = cursor.getString(columnIndex)
        }
        cursor?.close()
        return res
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode == RESULT_OK) {
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    data?.data?.let { uri ->
                        if (pickingImageType == 1) insPath = uri.toString() else polPath = uri.toString()
                        val bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                        if (bitmap != null) {
                            setImageForSelectedType(bitmap)
                            startDialog(R.layout.file_uploaded_popup)
                        }
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            if (pickingImageType == 1) insPath = photoURI.toString() else polPath = photoURI.toString()
                            val bitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            if (bitmap != null) {
                                setImageForSelectedType(bitmap)
                                startDialog(R.layout.file_uploaded_popup)
                            }
                        } else {
//                            Toast.makeText(this, "Camera capture failed.", Toast.LENGTH_SHORT).show()
                            showAlert("Camera capture failed.")
                        }
                    }
                }
            }
        }
    }

    private fun setImageForSelectedType(bitmap: Bitmap) {
        if (pickingImageType == 1) {
            bitmapIns = bitmap
            binding.carInsuranceImage.setImageBitmap(bitmap)
            binding.carInsuranceImage.visibility = View.VISIBLE
            binding.insPlaceholder.visibility = View.GONE
            // binding.check.visibility = View.VISIBLE
            // binding.removeInsImage.visibility = View.VISIBLE
        } else if (pickingImageType == 2) {
            bitmapPol = bitmap
            binding.pollutionImage.setImageBitmap(bitmap)
            binding.pollutionImage.visibility = View.VISIBLE
            binding.pucPlaceholder.visibility = View.GONE
            // binding.checkPollution.visibility = View.VISIBLE
            // binding.removePolImage.visibility = View.VISIBLE
        }
    }

    private fun uploadBitmaps(insBitmap: Bitmap, polBitmap: Bitmap) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val ts = System.currentTimeMillis()

        val insBytes = ImageCompressor.compressBitmap(insBitmap)
        builder.addFormDataPart("insurance_img", "${ts}_ins.jpg", insBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val polBytes = ImageCompressor.compressBitmap(polBitmap)
        builder.addFormDataPart("pollution_certificate_img", "${ts}_pol.jpg", polBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val insNo = binding.etInsNo.text.toString().trim()
        val expDate = binding.expiryDate.text.toString().trim()
        val polExpDate = binding.expiryDatePollution.text.toString().trim()

        getSharedPreferences("loginPref", MODE_PRIVATE).edit()
            .putString("insurance_number", insNo)
            .putString("car_expired_date", expDate)
            .putString("pollution_expired_date", polExpDate)
            .apply()

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@InsuranceNumberPhotoActivity, carid).toMutableMap()
        map["insurance_number"] = insNo
        map["car_expired_date"] = expDate
        map["pollution_expired_date"] = polExpDate

        for ((key, value) in map) {
            builder.addFormDataPart(key, value)
        }

        val requestBody = builder.build()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.carSignUp, requestBody)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            val status = obj.getString("status")

                            if (status == "200") {
                                val objectData = obj.getJSONObject("data")
                                val newCarId = objectData.getString("car_id")

//                                Toast.makeText(this@InsuranceNumberPhotoActivity, "Upload Success", Toast.LENGTH_SHORT).show()

                                val nextIntent = RegistrationFlowManager.getNextActivity(this@InsuranceNumberPhotoActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", newCarId)
                                    startActivity(nextIntent)
                                }
                            } else {
//                                Toast.makeText(this@InsuranceNumberPhotoActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                                showAlert(obj.getString("message"))
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
//                        Toast.makeText(this@InsuranceNumberPhotoActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                        showAlert("Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
//                    Toast.makeText(this@InsuranceNumberPhotoActivity, "Error: $e", Toast.LENGTH_LONG).show()
                    showAlert("Error: ${e.message}")
                }
            }
        }
    }
    private fun getFileDataFromDrawable(bitmap: Bitmap): ByteArray {
        val byteArrayOutputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 80, byteArrayOutputStream)
        return byteArrayOutputStream.toByteArray()
    }
}







