package com.oncab.driver.Fragment

import android.app.ProgressDialog
import android.content.Context.MODE_PRIVATE
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.facebook.shimmer.ShimmerFrameLayout
import com.oncab.driver.Adapter.InboxAdapter
import com.oncab.driver.R
import com.oncab.driver.databinding.InboxFragmentBinding
import org.json.JSONException
import org.json.JSONObject
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.oncab.driver.Model.InboxModel
import com.oncab.driver.Network.Urls

class InboxFragment : Fragment() {

    private var _binding: InboxFragmentBinding? = null
    private val binding get() = _binding!!
    private var adapter: InboxAdapter? = null
    private var categoryLists: MutableList<InboxModel> = ArrayList()
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = InboxFragmentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (isAdded) {
            progressDialog = ProgressDialog(requireContext())
        }

        sharedPreferences = requireActivity().getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.recInbox.layoutManager = LinearLayoutManager(requireContext())

        val dividerItemDecoration =
            DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL)

        ResourcesCompat.getDrawable(resources, R.drawable.recycler_divider, null)?.let {
            dividerItemDecoration.setDrawable(it)
        }

        binding.recInbox.addItemDecoration(dividerItemDecoration)

        // Retry button
        binding.refresh.setOnClickListener {
            getPlan()
        }

        getPlan()
    }

    private fun showToast(msg: String) {
        if (isAdded) {
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAlert(message: String) {
        if (!isAdded) return

        val view = layoutInflater.inflate(R.layout.dialog_message, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "OnCab Partner"
        tvMessage.text = message

        val dialog = AlertDialog.Builder(requireContext())
            .setView(view)
            .create()

        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnOk.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()

        // Set the width to 85% of the screen width to provide space on sides
        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.85).toInt()
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }


    private fun getPlan() {
        val context = context ?: return

        // Reset UI to loading state
        binding.shimmerView.startShimmer()
        binding.shimmerView.visibility = View.VISIBLE
        binding.recInbox.visibility = View.GONE
        binding.errorLayout.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Professional approach: Try the request first.
                val driverId = sharedPreferences.getString("driver_id", "") ?: ""
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driver_inbox, mapOf("driver_id" to driverId))
                
                withContext(Dispatchers.Main) {
                    if (_binding == null) return@withContext
                    
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            
                            if (status == "200" || status == "success") {
                                val jsonArray = jsonObject.optJSONArray("data")
                                categoryLists.clear()

                                if (jsonArray != null && jsonArray.length() > 0) {
                                    for (i in 0 until jsonArray.length()) {
                                        val obj = jsonArray.getJSONObject(i)
                                        categoryLists.add(
                                            InboxModel(
                                                obj.optString("id"),
                                                obj.optString("title"),
                                                obj.optString("description"),
                                                obj.optString("img")
                                            )
                                        )
                                    }
                                    adapter = InboxAdapter(categoryLists)
                                    binding.recInbox.adapter = adapter
                                    showContentLayout()
                                } else {
                                    showNoDataLayout() // Empty list
                                }
                            } else {
                                showNoDataLayout() 
                            }
                        } catch (e: JSONException) {
                            showNoDataLayout()
                        }
                    } else {
                        showNoDataLayout()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (_binding == null) return@withContext
                    
                    // Double check connectivity before showing Network Error
                    if (!com.oncab.driver.Classes.NetworkUtils.isNetworkAvailable(context)) {
                        showErrorLayout()
                    } else {
                        showNoDataLayout()
                    }
                }
            }
        }

        binding.networkNotFound.retryBtn.setOnClickListener {
            getPlan()
        }
    }

    private fun showContentLayout() {
        binding.shimmerView.stopShimmer()
        binding.shimmerView.visibility = View.GONE
        binding.errorLayout.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE
        binding.recInbox.visibility = View.VISIBLE
    }

    private fun showNoDataLayout() {
        binding.shimmerView.stopShimmer()
        binding.shimmerView.visibility = View.GONE
        binding.recInbox.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE
        binding.errorLayout.visibility = View.VISIBLE
    }

    private fun showErrorLayout() {
        binding.shimmerView.stopShimmer()
        binding.shimmerView.visibility = View.GONE
        binding.recInbox.visibility = View.GONE
        binding.errorLayout.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        progressDialog?.dismiss()
        _binding = null
    }
}


