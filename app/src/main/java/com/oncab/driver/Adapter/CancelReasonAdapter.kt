package com.oncab.driver.Adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.R

class CancelReasonAdapter(
    private val reasons: List<String>,
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<CancelReasonAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_cancel_reason, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.tvReason.text = reasons[position]
        holder.itemView.setOnClickListener { onClick(position) }
    }

    override fun getItemCount(): Int = reasons.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvReason: TextView = view.findViewById(R.id.tvReason)
    }
}
