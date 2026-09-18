package com.oncab.driver.Adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.ReferralHistoryModel
import com.oncab.driver.R

class ReferralHistoryAdapter(private val referralList: List<ReferralHistoryModel>) :
    RecyclerView.Adapter<ReferralHistoryAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.referral_view_holder, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val referral = referralList[position]
        holder.contactName.text = referral.name
        holder.contactNumber.text = referral.phone
        holder.referralAmount.text = "₹${referral.amount}"
        holder.referralDate.text = referral.date
    }

    override fun getItemCount(): Int = referralList.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val contactName: TextView = view.findViewById(R.id.contactName)
        val contactNumber: TextView = view.findViewById(R.id.contactNumber)
        val referralAmount: TextView = view.findViewById(R.id.referralAmount)
        val referralDate: TextView = view.findViewById(R.id.referralDate)
    }
}
