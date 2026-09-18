package com.oncab.driver.Adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.OfferModel
import com.oncab.driver.R

class OfferDetailsAdapter(var categoryLists: List<OfferModel>) : RecyclerView.Adapter<OfferDetailsAdapter.ViewHolder>() {
    private var context: Context? = null
    private var mListener: OnItemClickListner? = null

    interface OnItemClickListner {
        fun addCoupon(offerId: String?, amount: String?, position: Int, view: View?)
    }

    fun setOnItemClickListner(listener: OnItemClickListner?) {
        mListener = listener
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.offer_on_recharge_page, parent, false)
        context = parent.context
        return ViewHolder(view, mListener)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val offer = categoryLists[position]
        holder.offerText.text = "${offer.amount_type}% OFF"
        holder.discountPercentage.text = "${offer.amount_type}%"
    }

    override fun getItemCount(): Int = categoryLists.size

    inner class ViewHolder(itemView: View, listener: OnItemClickListner?) : RecyclerView.ViewHolder(itemView) {
        val offerText: TextView = itemView.findViewById(R.id.discountPercentageOff)
        val discountPercentage: TextView = itemView.findViewById(R.id.discountPercentage)
        val offerAppliedText: TextView = itemView.findViewById(R.id.offerAppliedText)
        val applyOffer: ConstraintLayout = itemView.findViewById(R.id.applyOffer)
        val tick: ImageView = itemView.findViewById(R.id.tick)
        val progressBar: ProgressBar = itemView.findViewById(R.id.progressBar1)

        init {
            applyOffer.setOnClickListener {
                if (listener != null) {
                    progressBar.visibility = View.VISIBLE
                    val position = adapterPosition
                    if (position != RecyclerView.NO_POSITION) {
                        val offerId = categoryLists[position].id
                        val amount = categoryLists[position].amount_type
                        listener.addCoupon(offerId, amount, position, itemView)
                    }
                }
            }
        }
    }
}
