package com.oncab.driver.Adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.EarningModel
import com.oncab.driver.R

class EarningAdapter(private var fullList: List<EarningModel>) : RecyclerView.Adapter<EarningAdapter.ViewHolder>() {
    private var displayedList: List<EarningModel> = ArrayList(fullList)
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.earning_history_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    fun filter(dateStr: String?, status: String?) {
        displayedList = fullList.filter { item ->
            val dateMatch = dateStr == null || item.date?.contains(dateStr, ignoreCase = true) == true
            
            // Smart Status matching: Recognize multiple "Completed" and "Cancelled" aliases
            val itemStatus = item.status?.lowercase() ?: ""
            val statusMatch = if (status == null) {
                true
            } else if (status.equals("Completed", ignoreCase = true)) {
                itemStatus.contains("complete") || itemStatus.contains("success") || 
                itemStatus == "1" || itemStatus.contains("approve") || 
                itemStatus.contains("deliver") || itemStatus.contains("finish")
            } else if (status.equals("Cancel", ignoreCase = true) || status.equals("Cancelled", ignoreCase = true)) {
                itemStatus.contains("cancel") || itemStatus.contains("decline") || 
                itemStatus.contains("reject")
            } else {
                itemStatus.contains(status.lowercase())
            }

            dateMatch && statusMatch
        }
        notifyDataSetChanged()
    }

    fun filterByDate(dateStr: String?) {
        filter(dateStr, null)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val earning = displayedList[position]
        holder.earningDate.text = earning.date
        holder.userName.text = earning.username
        
        var cleanSource = earning.source ?: "Unknown Pickup"
        var cleanDest = earning.destination ?: "Unknown Drop-off"

        try {
            val geocoder = android.location.Geocoder(holder.itemView.context, java.util.Locale.getDefault())
            val sLat = earning.sourceLat?.toDoubleOrNull()
            val sLng = earning.sourceLong?.toDoubleOrNull()
            if (sLat != null && sLng != null) {
                val addrs = geocoder.getFromLocation(sLat, sLng, 1)
                if (!addrs.isNullOrEmpty()) {
                    cleanSource = stripPlusCode(addrs[0].getAddressLine(0))
                }
            }
            val dLat = earning.destLat?.toDoubleOrNull()
            val dLng = earning.destLong?.toDoubleOrNull()
            if (dLat != null && dLng != null) {
                val addrs = geocoder.getFromLocation(dLat, dLng, 1)
                if (!addrs.isNullOrEmpty()) {
                    cleanDest = stripPlusCode(addrs[0].getAddressLine(0))
                }
            }
        } catch (e: Exception) {
            // Fallback to raw API strings
        }

        holder.source.text = cleanSource
        holder.destination.text = cleanDest
        holder.price.text = "₹ ${earning.amount}"

        val rawStatus = earning.status ?: ""
        
        // Display mapping as requested: Delivered -> COMPLETED, Cancelled by user -> CANCELLED
        val s = rawStatus.lowercase()
        val displayStatus = when {
            s.contains("deliver") || s.contains("finish") || s.contains("complete") || s.contains("success") -> "COMPLETED"
            s.contains("cancel") || s.contains("decline") || s.contains("reject") -> "CANCELLED"
            else -> rawStatus.uppercase()
        }
        
        holder.status.text = displayStatus
        if (rawStatus.contains("cancel", true) || rawStatus.contains("decline", true)) {
            holder.status.setTextColor(context?.resources?.getColor(R.color.red1, null) ?: android.graphics.Color.RED)
        } else {
            holder.status.setTextColor(context?.resources?.getColor(R.color.green, null) ?: android.graphics.Color.GREEN)
        }
    }

    private fun stripPlusCode(address: String): String {
        val parts = address.split(",").map { it.trim() }
        if (parts.isNotEmpty()) {
            val firstPart = parts[0]
            if (firstPart.contains("+") && firstPart.length <= 11) {
                return parts.drop(1).joinToString(", ")
            }
        }
        return address
    }

    override fun getItemCount(): Int = displayedList.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val earningDate: TextView = itemView.findViewById(R.id.Earningdate)
        val userName: TextView = itemView.findViewById(R.id.userName)
        val source: TextView = itemView.findViewById(R.id.source)
        val destination: TextView = itemView.findViewById(R.id.destination)
        val price: TextView = itemView.findViewById(R.id.price)
        val status: TextView = itemView.findViewById(R.id.status)
    }
}
