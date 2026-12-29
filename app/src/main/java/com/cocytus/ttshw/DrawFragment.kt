package com.cocytus.ttshw

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment

class DrawFragment : Fragment() {

    var drawView: DrawView? = null
        private set

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_draw, container, false)
        drawView = view.findViewById(R.id.draw_view)
        return view
    }

    override fun onDestroyView() {
        drawView = null
        super.onDestroyView()
    }
}
