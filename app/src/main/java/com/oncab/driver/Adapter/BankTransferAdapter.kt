package com.oncab.driver.Adapter

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.BankTransferModel
import com.oncab.driver.R

class BankTransferAdapter(private var fullList: List<BankTransferModel>) : RecyclerView.Adapter<BankTransferAdapter.ViewHolder>() {
    private var displayedList: List<BankTransferModel> = fullList
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.bank_transfer_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    fun filter(month: String?, status: String?) {
        displayedList = fullList.filter { item ->
            val monthMatch = if (month == null || month == "All" || month == "Month") true else {
                item.date?.contains(month, ignoreCase = true) == true
            }
            val statusMatch = if (status == null || status == "All" || status == "Filter") true else {
                item.status?.contains(status, ignoreCase = true) == true
            }
            monthMatch && statusMatch
        }
        notifyDataSetChanged()
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val transfer = displayedList[position]
        holder.amount.text = "₹ ${transfer.amount}"
        
        // Combine Date and Time
        val dateTime = if (!transfer.time.isNullOrEmpty()) "${transfer.date}, ${transfer.time}" else transfer.date
        holder.date.text = dateTime
        
        holder.title.text = if (transfer.method == "Bank Transfer") "Bank Withdrawal" else transfer.method
        
        // Use holderName field to show Reference ID or Holder Name based on what's available
        val txnId = transfer.transactionId ?: ""
        if (txnId.isNotEmpty() && txnId != "null") {
            holder.holderNameTv.text = "Ref: $txnId"
        } else {
            val hName = transfer.holderName ?: ""
            holder.holderNameTv.text = if (hName.isEmpty() || hName == "null") "Withdrawal Request" else hName
        }

        holder.statusTv.text = transfer.status?.uppercase() ?: "PENDING"

        when (transfer.status?.lowercase()) {
            "approved", "success", "completed" -> holder.statusTv.setTextColor(Color.parseColor("#3FA543"))
            "pending", "processing" -> holder.statusTv.setTextColor(Color.parseColor("#FF9801"))
            "failed", "rejected", "cancelled" -> holder.statusTv.setTextColor(Color.RED)
            else -> holder.statusTv.setTextColor(Color.BLACK)
        }
    }

    override fun getItemCount(): Int = displayedList.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val amount: TextView = itemView.findViewById(R.id.amount)
        val date: TextView = itemView.findViewById(R.id.referralDate)
        val title: TextView = itemView.findViewById(R.id.paymentTitle)
        val holderNameTv: TextView = itemView.findViewById(R.id.holderName)
        val statusTv: TextView = itemView.findViewById(R.id.status)
    }
}
