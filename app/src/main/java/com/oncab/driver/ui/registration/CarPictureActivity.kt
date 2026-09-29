package com.oncab.driver.ui.registration

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
//import com.oncab.driver.Classes.VehicleNumberValidator
import android.app.AlertDialog
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.oncab.driver.ui.registration.CarFitnessActivity
import com.oncab.driver.Auth.LoginActivity
import android.text.InputFilter
import android.text.Spanned
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityCarPictureBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class CarPictureActivity : BaseActivity() {

    companion object {
        private const val PICK_IMAGE_REQUEST = 101
        private const val CAMERA_IMAGE_REQUEST = 102
    }

    private lateinit var binding: ActivityCarPictureBinding

    private var carid: String? = null
    private var carPath: String? = null
    private var npPath: String? = null

    // 1 for Car Picture, 2 for Number Plate
    private var pickingImageType = 0

    private var bitmapCar: Bitmap? = null
    private var bitmapNP: Bitmap? = null

    private var dialogBuilder: AlertDialog.Builder? = null
    private var alertDialog: AlertDialog? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            pickByCamera()
        } else {
            showAlert("Camera permission is required to take photos. Please enable it in settings.")
        }
    }

    private fun checkCameraPermission() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            pickByCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun showAlert(message: String) {
        val view = layoutInflater.inflate(R.layout.dialog_message, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "OnCab Partner"
        tvMessage.text = message

        val dialog = AlertDialog.Builder(this)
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

    private fun restoreBitmaps() {
        carPath?.let {
            val uri = Uri.parse(it)
            bitmapCar = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.carImage.setImageBitmap(bitmapCar)
            binding.carImage.visibility = View.VISIBLE
            binding.carImagePlaceholder.visibility = View.GONE
        }
        npPath?.let {
            val uri = Uri.parse(it)
            bitmapNP = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.numberPlateImage.setImageBitmap(bitmapNP)
            binding.numberPlateImage.visibility = View.VISIBLE
            binding.numberPlatePlaceholder.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pickingImageType", pickingImageType)
        outState.putString("carPath", carPath)
        outState.putString("npPath", npPath)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

//        enableEdgeToEdge()

        binding = ActivityCarPictureBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            pickingImageType = savedInstanceState.getInt("pickingImageType")
            carPath = savedInstanceState.getString("carPath")
            npPath = savedInstanceState.getString("npPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")

            restoreBitmaps()
        }

//        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
//            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
//            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
//            insets
//        }


        carid = intent.getStringExtra("car_id")

        if (carid != null) {
            showAlert("Incorrect vehicle details will delay your account activation.")
        } else {
            Log.e("CarPictureActivity", "car_id null")
        }

        // Pre-fill if exists
        val sharedPrefs = getSharedPreferences("loginPref", MODE_PRIVATE)

        // Input filter for Registration Number (Alphanumeric only)
        val regFilter = InputFilter { source, start, end, _, _, _ ->
            for (i in start until end) {
                if (!source[i].isLetterOrDigit()) {
                    return@InputFilter ""
                }
            }
            null
        }

        binding.etCarNumber.filters = arrayOf(
            regFilter,
            InputFilter.LengthFilter(11)
        )
        binding.etCarColor.setOnClickListener {
            showColorSelectionDialog()
        }

        // Hint hiding logic
        binding.etCarNumber.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) binding.etCarNumber.hint = "" else binding.etCarNumber.hint = "Vehicle Registration Number (WB 01 AB 1234)"
        }

        // Click listener for Car Picture
        binding.constraintLayout2.setOnClickListener {
            pickingImageType = 1
            openDialog(R.layout.image_picker_popup)
        }

        // Click listener for Number Plate
        binding.constraintLayoutNumberPlate.setOnClickListener {
            pickingImageType = 2
            openDialog(R.layout.image_picker_popup)
        }

        binding.nextFab.setOnClickListener {
            val carNumber = binding.etCarNumber.text
                .toString()
                .trim()
                .replace("\\s".toRegex(), "")
                .uppercase()
            val carColor = binding.etCarColor.text.toString().trim()

            if (bitmapCar == null) {
                showAlert("Please add your car image")
                return@setOnClickListener
            }
            if (bitmapNP == null) {
                showAlert("Please add your number plate image")
                return@setOnClickListener
            }
            if (carNumber.isEmpty()) {
                showAlert("Please enter vehicle registration number")
                return@setOnClickListener
            }

            // Registration Number Validation (Standard Indian Format)
            // Pattern: AA 00 AA 0000 or AA 00 A 0000 (Allowing with/without spaces)
//            if (!VehicleNumberValidator.isValid(carNumber)) {
//                binding.etCarNumber.error =
//                    "Enter valid vehicle number (e.g. WB01AB1234)"
//                binding.etCarNumber.requestFocus()
//                return@setOnClickListener
//            }

            if (carColor.isEmpty()) {
                showAlert("Please enter car color")
                return@setOnClickListener
            }

            // Save text inputs to SharedPreferences
            sharedPrefs.edit().apply {
                putString("car_number", carNumber)
                putString("car_color", carColor)
                apply()
            }

            // Upload both images
            uploadBitmaps(bitmapCar!!, bitmapNP!!)
        }

        // Handle previousFab for back navigation
        binding.previousFab.setOnClickListener {
            onBackPressed()
        }

//        binding.removeCarImage.setOnClickListener {
//            bitmapCar = null
//            binding.carImage.setImageBitmap(null)
//            binding.carImage.visibility = View.GONE
//            binding.carImagePlaceholder.visibility = View.VISIBLE
//            binding.check.visibility = View.GONE
//            binding.removeCarImage.visibility = View.GONE
//        }
//
//        binding.removeNPImage.setOnClickListener {
//            bitmapNP = null
//            binding.numberPlateImage.setImageBitmap(null)
//            binding.numberPlateImage.visibility = View.GONE
//            binding.numberPlatePlaceholder.visibility = View.VISIBLE
//            binding.checkNumberPlate.visibility = View.GONE
//            binding.removeNPImage.visibility = View.GONE
//        }
    }

    private fun openDialog(layout: Int) {
        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder!!.setView(layoutView)

        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        camera.setOnClickListener {
            checkCameraPermission()
            alertDialog?.dismiss()
        }

        gallery.setOnClickListener {
            pickFromGallery()
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder!!.create()
        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog?.setCanceledOnTouchOutside(false)
        alertDialog?.show()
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
            }
            startActivityForResult(intent, CAMERA_IMAGE_REQUEST)
        }
    }

    private fun pickFromGallery() {
        val photoPickerIntent = Intent(Intent.ACTION_PICK)
        photoPickerIntent.type = "image/*"
        startActivityForResult(photoPickerIntent, PICK_IMAGE_REQUEST)
    }

    private fun startDialog(layout: Int) {
        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder!!.setView(layoutView)

        val compatButton = layoutView.findViewById<AppCompatButton>(R.id.ok)
        compatButton.setOnClickListener {
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder!!.create()
        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog?.setCanceledOnTouchOutside(false)
        alertDialog?.show()
    }

    private fun getPath(contentUri: Uri): String? {
        var res: String? = null
        val proj = arrayOf(MediaStore.Images.Media.DATA)
        val cursor: Cursor? = contentResolver.query(contentUri, proj, "", null, "")
        cursor?.let {
            if (it.moveToFirst()) {
                val columnIndex = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                res = it.getString(columnIndex)
            }
            it.close()
        }
        return res
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode == RESULT_OK) {
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    data?.data?.let { uri ->
                        if (pickingImageType == 1) carPath = uri.toString() else npPath = uri.toString()
                        val capturedBitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                        if (capturedBitmap != null) {
                            setImageForSelectedType(capturedBitmap)
                            startDialog(R.layout.file_uploaded_popup)
                        }
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            if (pickingImageType == 1) carPath = photoURI.toString() else npPath = photoURI.toString()
                            val capturedBitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            if (capturedBitmap != null) {
                                setImageForSelectedType(capturedBitmap)
                                startDialog(R.layout.file_uploaded_popup)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun showColorSelectionDialog() {
        val colorData = listOf(
            Pair("White", "#FFFFFF"),
            Pair("Silver", "#C0C0C0"),
            Pair("Grey", "#808080"),
            Pair("Black", "#000000"),
            Pair("Blue", "#0000FF"),
            Pair("Red", "#FF0000"),
            Pair("Brown", "#A52A2A"),
            Pair("Yellow", "#FFFF00"),
            Pair("Orange", "#FFA500"),
            Pair("Green", "#008000"),
            Pair("Other", "#00000000")
        )

        val adapter = object : ArrayAdapter<Pair<String, String>>(this, android.R.layout.select_dialog_item, colorData) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                val item = getItem(position)!!

                val size = (24 * resources.displayMetrics.density).toInt()
                val drawable = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (item.first == "Other") {
                        setStroke((1.5 * resources.displayMetrics.density).toInt(), Color.GRAY)
                        setColor(Color.TRANSPARENT)
                    } else {
                        setColor(Color.parseColor(item.second))
                        if (item.first == "White") {
                            setStroke(1, Color.LTGRAY)
                        }
                    }
                    setBounds(0, 0, size, size)
                }

                view.text = item.first
                view.compoundDrawablePadding = (16 * resources.displayMetrics.density).toInt()
                view.setCompoundDrawables(drawable, null, null, null)
                view.gravity = Gravity.CENTER_VERTICAL

                val padding = (12 * resources.displayMetrics.density).toInt()
                view.setPadding(padding * 2, padding, padding, padding)

                return view
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Select Car Color")
            .setAdapter(adapter) { _, which ->
                val selected = colorData[which]
                if (selected.first == "Other") {
                    showCustomColorInputDialog()
                } else {
                    binding.etCarColor.setText(selected.first)
                }
            }
            .show()
    }

    private fun showCustomColorInputDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Enter Car Color")

        val input = android.widget.EditText(this)
        input.inputType = android.view.inputmethod.EditorInfo.TYPE_CLASS_TEXT
        input.hint = "Enter color name"
        val padding = (16 * resources.displayMetrics.density).toInt()
        val container = android.widget.FrameLayout(this)
        container.setPadding(padding, padding / 2, padding, 0)
        container.addView(input)

        builder.setView(container)
        builder.setPositiveButton("OK") { _, _ ->
            val color = input.text.toString().trim()
            if (color.isNotEmpty()) {
                binding.etCarColor.setText(color)
            }
        }
        builder.setNegativeButton("Cancel") { dialog, _ -> dialog.cancel() }
        builder.show()
    }

    private fun setImageForSelectedType(bitmap: Bitmap) {
        if (pickingImageType == 1) {
            bitmapCar = bitmap
            binding.carImage.setImageBitmap(bitmap)
            binding.carImage.visibility = View.VISIBLE
            binding.carImagePlaceholder.visibility = View.GONE
//            binding.check.visibility = View.VISIBLE
//            binding.removeCarImage.visibility = View.VISIBLE
        } else if (pickingImageType == 2) {
            bitmapNP = bitmap
            binding.numberPlateImage.setImageBitmap(bitmap)
            binding.numberPlateImage.visibility = View.VISIBLE
            binding.numberPlatePlaceholder.visibility = View.GONE
//            binding.checkNumberPlate.visibility = View.VISIBLE
//            binding.removeNPImage.visibility = View.VISIBLE
        }
    }

    private fun uploadBitmaps(carBitmap: Bitmap, npBitmap: Bitmap) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)

        val ts = System.currentTimeMillis()
        val carBytes = ImageCompressor.compressBitmap(carBitmap)
        builder.addFormDataPart(
            "car_img", "${ts}_car.jpg",
            carBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
        )

        val npBytes = ImageCompressor.compressBitmap(npBitmap)
        builder.addFormDataPart(
            "number_plate_img", "${ts}_np.jpg",
            npBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
        )

        val map = HashMap<String, String>()
        map.putAll(com.oncab.driver.Classes.AppData.getVehicleParams(this@CarPictureActivity, carid ?: ""))
        val carNumber = binding.etCarNumber.text.toString()
        val carColor = binding.etCarColor.text.toString()
        map["car_number"] = carNumber
        map["car_color"] = carColor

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
                                val dataObj = obj.getJSONObject("data")
                                val car_id = dataObj.getString("car_id")
                                val prefsManager = com.oncab.driver.Classes.PrefsManager(this@CarPictureActivity)
                                prefsManager.carId = car_id

                                val nextIntent = RegistrationFlowManager.getNextActivity(this@CarPictureActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", car_id)
                                    startActivity(nextIntent)
                                } else {
                                    openRegistrationCompleteDialog(R.layout.registration_complete_popup)
                                }
                            } else {
                                showAlert(obj.getString("message"))
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        showAlert("Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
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

    private fun openRegistrationCompleteDialog(layout: Int) {
        val layoutView = layoutInflater.inflate(layout, null)
        val okBtn = layoutView.findViewById<AppCompatButton>(R.id.okBtn2)

        val dialog = AlertDialog.Builder(this).apply {
            setView(layoutView)
        }.create().apply {
            setCanceledOnTouchOutside(false)
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            show()
        }

        okBtn.setOnClickListener {
            startActivity(Intent(applicationContext, LoginActivity::class.java))
            finish()
            dialog.dismiss()
        }
    }
}
