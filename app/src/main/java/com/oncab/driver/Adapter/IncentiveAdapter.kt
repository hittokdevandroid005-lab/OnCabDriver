package com.oncab.driver.Adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.widget.AppCompatButton
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.IncentiveModel
import com.oncab.driver.R

import java.text.SimpleDateFormat
import java.util.Locale

class IncentiveAdapter(
    private var list: List<IncentiveModel>,
    private val completedRides: Int,
    private val onClaimClicked: (IncentiveModel) -> Unit
) : RecyclerView.Adapter<IncentiveAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.trips_view_holder, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = list[position]
        
        // Use the new API fields: complete_trip, number_trip
        val completedInRow = item.complete_trip.toIntOrNull() ?: 0
        val targetInRow = item.number_trip.toIntOrNull() ?: item.number.toIntOrNull() ?: 0
        
        holder.totalTripCount.text = targetInRow.toString()
        holder.completedTripCount.text = completedInRow.toString()
        holder.incentivePrice.text = "₹${item.amount}"
        
        holder.progressBar.max = targetInRow
        holder.progressBar.progress = completedInRow.coerceAtMost(targetInRow)
        
        // Format and Bind Time Limit
        val dateFormats = listOf(
            SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH),
            SimpleDateFormat("EEE, MMM dd yyyy hh:mm a", Locale.ENGLISH),
            SimpleDateFormat("EEE, MMM dd", Locale.ENGLISH),
            SimpleDateFormat("EEE, MMM dd yyyy", Locale.ENGLISH)
        )
        val outputFormat = SimpleDateFormat("MMM dd", Locale.ENGLISH)
        
        var startFormatted = item.start_date
        var endFormatted = item.end_date

        for (format in dateFormats) {
            try {
                if (startFormatted.isNotEmpty()) {
                    val start = format.parse(startFormatted)
                    if (start != null) startFormatted = outputFormat.format(start)
                }
                if (endFormatted.isNotEmpty()) {
                    val end = format.parse(endFormatted)
                    if (end != null) endFormatted = outputFormat.format(end)
                }
            } catch (e: Exception) { continue }
        }
        
        holder.itemTimeLimit.text = "$startFormatted - $endFormatted"

        // Update Lock/Claim UI
        if (item.status.equals("Claimed", ignoreCase = true)) {
            holder.lock.setImageResource(R.drawable.adobe_express_file) // checkmark
            holder.lock.alpha = 1.0f
            holder.btnClaim.visibility = View.GONE
            holder.statusText.text = "Claimed"
            holder.statusText.setTextColor(holder.itemView.context.resources.getColor(R.color.green, null))
        } else if (item.can_claim) {
            holder.lock.setImageResource(R.drawable.adobe_express_file)
            holder.lock.alpha = 1.0f
            holder.btnClaim.visibility = View.VISIBLE
            holder.statusText.text = "trips" // Reset to default
            holder.statusText.setTextColor(holder.itemView.context.resources.getColor(R.color.black, null))
            holder.btnClaim.setOnClickListener { onClaimClicked(item) }
        } else {
            holder.lock.setImageResource(R.drawable.lock)
            holder.lock.alpha = 0.5f
            holder.btnClaim.visibility = View.GONE
            holder.statusText.text = "trips"
            holder.statusText.setTextColor(holder.itemView.context.resources.getColor(R.color.black, null))
        }
    }

    override fun getItemCount(): Int = list.size

    fun updateList(newList: List<IncentiveModel>) {
        this.list = newList
        notifyDataSetChanged()
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val lock: ImageView = view.findViewById(R.id.lock)
        val completedTripCount: TextView = view.findViewById(R.id.completedTripCount)
        val totalTripCount: TextView = view.findViewById(R.id.totalTripCount)
        val incentivePrice: TextView = view.findViewById(R.id.incentivePrice)
        val progressBar: ProgressBar = view.findViewById(R.id.progressBar)
        val itemTimeLimit: TextView = view.findViewById(R.id.itemTimeLimit)
        val btnClaim: AppCompatButton = view.findViewById(R.id.btnClaim)
        val statusText: TextView = view.findViewById(R.id.textView49) // reusing existing textview for "trips" or status
    }
}
