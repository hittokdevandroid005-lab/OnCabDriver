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
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.oncab.driver.Model.VehicleTypeModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Classes.FacebookAnalyticsHelper
import com.oncab.driver.databinding.ActivityVehicleTypeBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ActivityVehicleType : BaseActivity() {

    private lateinit var binding: ActivityVehicleTypeBinding
    private val typeModels = ArrayList<VehicleTypeModel>()
    private var selectedName = ""
    private var selectedId = ""
    private var phone: String? = null
    private lateinit var vehicleAdapter: VehicleAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityVehicleTypeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Log Facebook View Content Event
        FacebookAnalyticsHelper.logViewContent(this, "Vehicle Selection", "Onboarding_Step_1")

        phone = intent.getStringExtra("phone")
        Log.e("phone numebr", phone ?: "")

        getSharedPreferences("loginPref", MODE_PRIVATE).edit().putString("Phone", phone).apply()

        binding.rvVehicleTypes.layoutManager = GridLayoutManager(this, 2)
        vehicleAdapter = VehicleAdapter(typeModels)
        binding.rvVehicleTypes.adapter = vehicleAdapter

        getVehicleTypes()

        binding.btnContinue.setOnClickListener {
            if (selectedId.isEmpty()) {
                Toast.makeText(this@ActivityVehicleType, "Please select a vehicle type first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            getSharedPreferences("loginPref", MODE_PRIVATE).edit().apply {
                putString("Phone", phone)
                putString("vehicle_type_id", selectedId)
                putString("vehicle_type_name", selectedName)
                apply()
            }
            // Also persist vehicle_type_id permanently (survives logout)
            getSharedPreferences("permanentPref", MODE_PRIVATE).edit()
                .putString("vehicle_type_id", selectedId).apply()
            // Reset skip flags for fresh registration
            RegistrationFlowManager.resetSkipFlags(this)
            startActivity(Intent(this@ActivityVehicleType, DriverDetailsActivity::class.java).putExtra("phone", phone))
        }
    }

    private fun getVehicleTypes() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.vehicle_type, emptyMap())
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj1 = JSONObject(response.body()?.string() ?: "")
                            if (obj1.getString("status").equals("200", ignoreCase = true)) {
                                val jsonArray = obj1.getJSONArray("data")
                                typeModels.clear()
                                for (i in 0 until jsonArray.length()) {
                                    val innerObj = jsonArray.getJSONObject(i)
                                    typeModels.add(VehicleTypeModel(innerObj.getString("id"), innerObj.getString("name")))
                                }
                                vehicleAdapter.notifyDataSetChanged()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            Toast.makeText(this@ActivityVehicleType, "Failed to load vehicle options. Please try again.", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(this@ActivityVehicleType, "Server communication error.", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ActivityVehicleType, "Please check your internet and try again.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun getVehicleImage(vehicleId: String?): Int {
        return when (vehicleId) {
            "1" -> R.drawable.bike
            "2" -> R.drawable.erickshaw
            "3" -> R.drawable.auto
            "4" -> R.drawable.car
            "5" -> R.drawable.rickshaw
            "6" -> R.drawable.bus
            else -> R.drawable.rickshaw
        }
    }

    inner class VehicleAdapter(private val list: ArrayList<VehicleTypeModel>) : RecyclerView.Adapter<VehicleAdapter.VehicleViewHolder>() {

        private var selectedPosition = -1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VehicleViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_vehicle_card, parent, false)
            return VehicleViewHolder(view)
        }

        override fun onBindViewHolder(holder: VehicleViewHolder, position: Int) {
            val model = list[position]

            holder.tvVehicleName.text = model.name

            // Set local image based on vehicle ID
            holder.ivVehicleIcon.setImageResource(
                getVehicleImage(model.id)
            )

            if (selectedPosition == position) {
                holder.cardContainer.strokeColor = Color.parseColor("#1E1E1E")
                holder.cardContainer.strokeWidth = 4
                holder.cardContainer.setCardBackgroundColor(Color.parseColor("#F0F0F0"))
            } else {
                holder.cardContainer.strokeColor = Color.parseColor("#E0E0E0")
                holder.cardContainer.strokeWidth = 2
                holder.cardContainer.setCardBackgroundColor(Color.parseColor("#FFFFFF"))
            }

            holder.cardContainer.setOnClickListener {
                selectedName = model.name ?: ""
                selectedId = model.id ?: ""

                val previousItem = selectedPosition
                selectedPosition = holder.adapterPosition

                if (previousItem != -1) {
                    notifyItemChanged(previousItem)
                }
                notifyItemChanged(selectedPosition)
            }
        }

        override fun getItemCount(): Int = list.size

        inner class VehicleViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val cardContainer: MaterialCardView = itemView.findViewById(R.id.cardContainer)
            val tvVehicleName: TextView = itemView.findViewById(R.id.tvVehicleName)
            val ivVehicleIcon: ImageView = itemView.findViewById(R.id.ivVehicleIcon)
        }
    }
}







