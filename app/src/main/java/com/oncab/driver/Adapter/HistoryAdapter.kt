package com.oncab.driver.Adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.HistoryModel
import com.oncab.driver.R

class HistoryAdapter(var categoryLists: List<HistoryModel>) : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.recharge_history_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val history = categoryLists[position]
        holder.planAmount.text = "₹ ${history.amount}"
        holder.offerText.text = history.order_date
        holder.paymentMode.text = history.method
        holder.refNumber.text = history.transaction_id
        holder.rechargeDate.text = history.date
    }

    override fun getItemCount(): Int = categoryLists.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val offerText: TextView = itemView.findViewById(R.id.orderDescription)
        val planAmount: TextView = itemView.findViewById(R.id.planAmount)
        val paymentMode: TextView = itemView.findViewById(R.id.paymentMode)
        val refNumber: TextView = itemView.findViewById(R.id.refNumber)
        val rechargeDate: TextView = itemView.findViewById(R.id.rechargeDate)
    }
}
