package com.oncab.driver.ui.booking

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.firebase.database.*
import com.oncab.driver.Adapter.ChatAdapter
import com.oncab.driver.Adapter.QuickMessageAdapter
import com.oncab.driver.Model.CommunityChatMessage
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityChatBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class ChatActivity : AppCompatActivity() {

    private lateinit var binding: ActivityChatBinding
    private lateinit var chatRef: DatabaseReference
    private lateinit var presenceRef: DatabaseReference
    private lateinit var otherPresenceRef: DatabaseReference
    private val messageList = mutableListOf<CommunityChatMessage>()
    private lateinit var adapter: ChatAdapter
    
    private var orderId: String = ""
    private var driverId: String = ""
    private var passengerId: String = ""
    private var driverName: String = ""
    private var passengerName: String = ""
    private var passengerMobile: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityChatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = getSharedPreferences("loginPref", MODE_PRIVATE)
        driverId = prefs.getString("driver_id", "") ?: ""
        driverName = prefs.getString("driver_name", "Driver") ?: "Driver"
        
        orderId = intent.getStringExtra("order_id") ?: ""
        passengerId = intent.getStringExtra("passenger_id") ?: ""
        passengerName = intent.getStringExtra("passenger_name") ?: "Passenger"
        passengerMobile = intent.getStringExtra("passenger_mobile") ?: ""

        if (orderId.isEmpty()) {
            Toast.makeText(this, "Invalid Order", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupUI()
        setupFirebase()
    }

    private fun setupUI() {
        binding.tvHeaderName.text = passengerName
        binding.btnBack.setOnClickListener { finish() }
        binding.btnCallUser.setOnClickListener {
            if (passengerMobile.isNotEmpty()) {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$passengerMobile")))
            }
        }

        adapter = ChatAdapter(messageList, driverId) { message ->
            // Optional: Handle long click for delete/edit if needed
        }
        binding.rvChat.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        binding.rvChat.adapter = adapter

        val quickMessages = listOf(
            "I have arrived",
            "I am waiting at the pickup spot",
            "Traffic is heavy, coming in 5 mins",
            "Please call me"
        )
        binding.rvQuickMessages.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvQuickMessages.adapter = QuickMessageAdapter(quickMessages) { msg ->
            sendMessage(msg)
        }

        binding.btnSend.setOnClickListener {
            val text = binding.etMessage.text.toString().trim()
            if (text.isNotEmpty()) {
                sendMessage(text)
                binding.etMessage.setText("")
            }
        }
    }

    private fun setupFirebase() {
        // Use the flat path to match User App exactly
        chatRef = FirebaseDatabase.getInstance().getReference("order_chats").child(orderId)
        presenceRef = chatRef.child("presence").child("driver")
        otherPresenceRef = chatRef.child("presence").child("user")

        // Presence Tracking
        presenceRef.setValue(true)
        presenceRef.onDisconnect().removeValue()

        // Listen if Passenger (User) is Online
        otherPresenceRef.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val isOnline = snapshot.getValue(Boolean::class.java) ?: false
                binding.ivOnlineIndicator.visibility = if (isOnline) View.VISIBLE else View.GONE
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        // Message Sync
        chatRef.addChildEventListener(object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                if (snapshot.key == "presence") return
                
                val message = snapshot.getValue(CommunityChatMessage::class.java)
                message?.let {
                    it.messageId = snapshot.key ?: ""
                    // Avoid duplicate messages
                    if (messageList.none { m -> m.messageId == it.messageId }) {
                        messageList.add(it)
                        messageList.sortBy { m -> m.timestamp }
                        adapter.notifyDataSetChanged()
                        binding.rvChat.scrollToPosition(messageList.size - 1)
                    }
                }
            }
            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(snapshot: DataSnapshot) {}
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun sendMessage(text: String) {
        val timestamp = System.currentTimeMillis()
        val msg = CommunityChatMessage(
            senderId = driverId,
            senderName = driverName,
            message = text,
            timestamp = timestamp
        )
        
        // Push directly under orderId to match User App flat structure
        chatRef.push().setValue(msg)

        // Trigger push notification via your API
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "user_id" to passengerId,
                    "driver_id" to driverId,
                    "order_id" to orderId,
                    "message" to text,
                    "sender_type" to "Driver"
                )
                com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.chat, params)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::presenceRef.isInitialized) {
            presenceRef.setValue(true)
        }
    }

    override fun onPause() {
        super.onPause()
        if (::presenceRef.isInitialized) {
            presenceRef.setValue(false)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::presenceRef.isInitialized) {
            presenceRef.removeValue()
        }
    }
}
