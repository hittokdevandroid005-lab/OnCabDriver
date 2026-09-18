package com.oncab.driver.Adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.OfferModel
import com.oncab.driver.R

class OfferAdapter(var categoryLists: List<OfferModel>) : RecyclerView.Adapter<OfferAdapter.ViewHolder>() {
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.offer_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val offer = categoryLists[position]
        
        // Match the updated XML IDs and visual style
        holder.offerBadge.text = "OFFER"
        holder.discountPercentageOff.text = "${offer.amount_type}% OFF"
        holder.discountDescription.text = offer.desc
        
        // Hide/Show optional fields if needed
        holder.termAndCondition.visibility = View.VISIBLE
    }

    override fun getItemCount(): Int {
        return categoryLists.size
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val offerBadge: TextView = itemView.findViewById(R.id.offerBadge)
        val discountPercentageOff: TextView = itemView.findViewById(R.id.discountPercentageOff)
        val discountDescription: TextView = itemView.findViewById(R.id.discountDescription)
        val termAndCondition: TextView = itemView.findViewById(R.id.termAndCondition)
    }
}
