package com.oncab.driver.Adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.oncab.driver.Model.InboxModel
import com.oncab.driver.R

class InboxAdapter(var categoryLists: List<InboxModel>) : RecyclerView.Adapter<InboxAdapter.ViewHolder>() {
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_notification_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = categoryLists[position]
        holder.notificationDesc.text = item.desc
        holder.notificationTitle.text = item.title

        context?.let {
            Glide.with(it)
                .load(item.img)
                .into(holder.notification_image)
        }
    }

    override fun getItemCount(): Int = categoryLists.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val notificationTitle: TextView = itemView.findViewById(R.id.notificationTitle)
        val notificationDesc: TextView = itemView.findViewById(R.id.notificationDesc)
        val notification_image: ImageView = itemView.findViewById(R.id.notification_image)
    }
}
