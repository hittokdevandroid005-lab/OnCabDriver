package com.oncab.driver.Adapter

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.AppCompatButton
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.RechargePlanModel
import com.oncab.driver.R
import com.oncab.driver.ui.wallet.RechargeDetails

class RechargeAdapter(var categoryLists: List<RechargePlanModel>) : RecyclerView.Adapter<RechargeAdapter.ViewHolder>() {
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.popular_recharge_plan_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val plan = categoryLists[position]

        holder.offerText.text = plan.name
        holder.validity.text = "${plan.validityDay} days"
        holder.planAmount.text = " ${plan.amount}"

        holder.itemView.setOnClickListener {
            openDetails(plan)
        }

        holder.getRecharge.setOnClickListener {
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
            }
            ctx.startActivity(intent)
        }
    }

    override fun getItemCount(): Int = categoryLists.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val offerText: TextView = itemView.findViewById(R.id.textView24)
        val planAmount: TextView = itemView.findViewById(R.id.textView25)
        val validity: TextView = itemView.findViewById(R.id.validity)
        val getRecharge: AppCompatButton = itemView.findViewById(R.id.getRecharge)
    }
}
