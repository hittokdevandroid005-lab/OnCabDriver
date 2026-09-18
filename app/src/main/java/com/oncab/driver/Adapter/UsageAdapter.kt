package com.oncab.driver.Adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.UsageModel
import com.oncab.driver.R

class UsageAdapter(private val usageList: List<UsageModel>) : RecyclerView.Adapter<UsageAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.usage_view_holder, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val usage = usageList[position]
        
        holder.dateText.text = usage.date ?: ""
        holder.onlineTime.text = usage.onlineTime ?: ""
        holder.offlineTime.text = usage.offlineTime ?: ""
        holder.serviceTime.text = usage.serviceTime ?: ""
        holder.totalTrip.text = usage.totalTrips ?: ""
        holder.earning.text = "₹${usage.earning ?: "0"}"
    }

    override fun getItemCount(): Int = usageList.size

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val dateText: TextView = itemView.findViewById(R.id.dateText)
        val onlineTime: TextView = itemView.findViewById(R.id.onlineTime)
        val offlineTime: TextView = itemView.findViewById(R.id.offlineTime)
        val serviceTime: TextView = itemView.findViewById(R.id.serviceTime)
        val totalTrip: TextView = itemView.findViewById(R.id.totalTrip)
        val earning: TextView = itemView.findViewById(R.id.earning)
    }
}
