package com.oncab.driver.Adapter

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.RechargePlanModel
import com.oncab.driver.R
import com.oncab.driver.ui.wallet.RechargeDetails

class RechargePlanAdapter(
    var categoryLists: List<RechargePlanModel>,
    private var friendId: String? = null
) : RecyclerView.Adapter<RechargePlanAdapter.ViewHolder>() {
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.recharge_plan_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val plan = categoryLists[position]
        holder.offerText.text = plan.name
        holder.validity.text = "${plan.validityDay} Days"
        holder.planAmount.text = " ${plan.amount}"

        holder.validityInHours.text = "( ${plan.validityHours} hrs )"

        holder.cardRecharge.setOnClickListener {
            openDetails(plan)
        }

        holder.buyBtn.setOnClickListener {
            openDetails(plan)
        }
    }

    private fun openDetails(plan: RechargePlanModel) {
        context?.let { ctx ->
            val intent = Intent(ctx, RechargeDetails::class.java).apply {
                putExtra("id", plan.id)
                putExtra("validity", plan.validityDay)
                putExtra("offer", plan.name)
                putExtra("amount", plan.amount)
                putExtra("desc", plan.description)
                if (friendId != null) {
                    putExtra("friend_id", friendId)
                }
            }
            ctx.startActivity(intent)
        }
    }

    override fun getItemCount(): Int = categoryLists.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val offerText: TextView = itemView.findViewById(R.id.offerText)
        val planAmount: TextView = itemView.findViewById(R.id.planAmount)
        val validity: TextView = itemView.findViewById(R.id.validityInDays)
        val cardRecharge: ConstraintLayout = itemView.findViewById(R.id.card)
        val validityInHours: TextView = itemView.findViewById(R.id.validityInHours)
        val termAndCondition: TextView = itemView.findViewById(R.id.termAndCondition)
        val buyBtn: View = itemView.findViewById(R.id.buy)
    }
}

