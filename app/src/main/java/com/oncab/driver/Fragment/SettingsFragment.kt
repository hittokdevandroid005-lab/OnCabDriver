package com.oncab.driver.Fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.oncab.driver.R
import com.oncab.driver.TTSManager

class SettingsFragment : Fragment() {

    private var ttsManager: TTSManager? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.fragment_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ttsManager = TTSManager(requireContext())

        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val current = prefs.getString("tts_lang", "en") ?: "en"

        val rg = view.findViewById<RadioGroup>(R.id.rgLang)
        val rbEn = view.findViewById<RadioButton>(R.id.rbEn)
        val rbHi = view.findViewById<RadioButton>(R.id.rbHi)
        val rbBn = view.findViewById<RadioButton>(R.id.rbBn)
        val btnSave = view.findViewById<Button>(R.id.btnSave)
        val btnTest = view.findViewById<Button>(R.id.btnTest)

        when (current.lowercase()) {
            "hi", "hi-in" -> rbHi.isChecked = true
            "bn", "bn-in", "bn-bd" -> rbBn.isChecked = true
            else -> rbEn.isChecked = true
        }

        btnSave.setOnClickListener {
            val selected = when (rg.checkedRadioButtonId) {
                R.id.rbHi -> "hi"
                R.id.rbBn -> "bn"
                else -> "en"
            }
            prefs.edit().putString("tts_lang", selected).apply()
            Toast.makeText(requireContext(), "Saved", Toast.LENGTH_SHORT).show()
        }

        btnTest.setOnClickListener {
            val selected = when (rg.checkedRadioButtonId) {
                R.id.rbHi -> "hi"
                R.id.rbBn -> "bn"
                else -> "en"
            }
            ttsManager?.setLanguage(selected)
            val msg = when (selected) {
                "hi" -> "यह एक परीक्षण है"
                "bn" -> "এটি একটি টেস্ট"
                else -> "This is a test"
            }
            ttsManager?.speak(msg)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        try { ttsManager?.stop() } catch (_: Exception) {}
    }
}