package com.oncab.driver.Fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.fragment.app.Fragment
import com.oncab.driver.R
import com.oncab.driver.ui.main.BusActivity

class PassengerBoardedFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_passenger_boarded, container, false)
        view.findViewById<Button>(R.id.btn_next_passenger)?.setOnClickListener {
            (activity as? BusActivity)?.replaceFragment(VerifyPassengerFragment())
        }
        return view
    }
}
