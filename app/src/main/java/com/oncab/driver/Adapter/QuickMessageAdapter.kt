package com.oncab.driver.Adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.R

class QuickMessageAdapter(
    private val quickMessages: List<String>,
    private val onClick: (String) -> Unit
) : RecyclerView.Adapter<QuickMessageAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_quick_message, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val msg = quickMessages[position]
        holder.tvQuickMessage.text = msg
        holder.itemView.setOnClickListener { onClick(msg) }
    }

    override fun getItemCount(): Int = quickMessages.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvQuickMessage: TextView = view.findViewById(R.id.tvQuickMessage)
    }
}
