package com.oncab.driver.Adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.oncab.driver.Model.CommunityChatMessage
import com.oncab.driver.R
import java.text.SimpleDateFormat
import java.util.*

class ChatAdapter(
    private val messages: List<CommunityChatMessage>,
    private val currentDriverId: String,
    private val onLongClick: (CommunityChatMessage) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val VIEW_TYPE_DRIVER = 1
    private val VIEW_TYPE_USER = 2

    override fun getItemViewType(position: Int): Int {
        return if (messages[position].senderId == currentDriverId) {
            VIEW_TYPE_DRIVER
        } else {
            VIEW_TYPE_USER
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == VIEW_TYPE_DRIVER) {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_driver, parent, false)
            DriverViewHolder(view)
        } else {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_user, parent, false)
            UserViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = messages[position]
        val timeStr = if (message.timestamp > 0) {
            SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(message.timestamp))
        } else {
            "--:--"
        }

        if (holder is DriverViewHolder) {
            holder.tvMessage.text = message.message
            holder.tvTime.text = timeStr
            holder.itemView.setOnLongClickListener {
                onLongClick(message)
                true
            }
        } else if (holder is UserViewHolder) {
            holder.tvSenderName.text = message.senderName.ifEmpty { "Customer" }
            holder.tvMessage.text = message.message
            holder.tvTime.text = timeStr
        }
    }

    override fun getItemCount(): Int = messages.size

    inner class DriverViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvMessage: TextView = view.findViewById(R.id.tvMessage)
        val tvTime: TextView = view.findViewById(R.id.tvTime)
    }

    inner class UserViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvSenderName: TextView = view.findViewById(R.id.tvSenderName)
        val tvMessage: TextView = view.findViewById(R.id.tvMessage)
        val tvTime: TextView = view.findViewById(R.id.tvTime)
    }
}
