package com.oncab.driver.Adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.ContactModel
import com.oncab.driver.R

class ContactAdapter(
    var categoryLists: List<ContactModel>,
    private val onInviteClick: (ContactModel) -> Unit
) : RecyclerView.Adapter<ContactAdapter.ViewHolder>() {
    private var context: Context? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.invite_contact_view_holder, parent, false)
        context = parent.context
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val contact = categoryLists[position]
        holder.planAmount.text = contact.phone
        holder.offerText.text = contact.name

        holder.itemView.findViewById<View>(R.id.invite).setOnClickListener {
            onInviteClick(contact)
        }
    }

    override fun getItemCount(): Int = categoryLists.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val offerText: TextView = itemView.findViewById(R.id.contactName)
        val planAmount: TextView = itemView.findViewById(R.id.contactNumber)
    }
}