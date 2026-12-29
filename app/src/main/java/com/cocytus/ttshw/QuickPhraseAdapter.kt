package com.cocytus.ttshw

import android.content.Context
import android.content.SharedPreferences
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class QuickPhraseAdapter(
    context: Context,
    var maxItems: Int,
    private val activity: MainActivity
) : RecyclerView.Adapter<QuickPhraseAdapter.ViewHolder>() {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val iconAdd: ImageView = view.findViewById(R.id.icon_add)
        val textPhrase: TextView = view.findViewById(R.id.text_phrase)
        val iconDelete: ImageView = view.findViewById(R.id.icon_delete)
    }

    override fun getItemCount(): Int = maxItems

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_quick_phrase, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val phrase = prefs.getString("phrase_$position", null)

        if (phrase.isNullOrEmpty()) {
            holder.iconAdd.visibility = View.VISIBLE
            holder.textPhrase.visibility = View.GONE
            holder.iconDelete.visibility = View.GONE

            val addClick = View.OnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    activity.showAddQuickPhraseDialog(pos)
                }
            }
            holder.iconAdd.setOnClickListener(addClick)
            holder.itemView.setOnClickListener(addClick)
            holder.textPhrase.setOnClickListener(null)
            holder.iconDelete.setOnClickListener(null)
        } else {
            holder.iconAdd.visibility = View.GONE
            holder.textPhrase.visibility = View.VISIBLE
            holder.iconDelete.visibility = View.VISIBLE
            holder.textPhrase.text = phrase

            val playClick = View.OnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val currentPhrase = prefs.getString("phrase_$pos", phrase) ?: phrase
                    activity.onPhraseClicked(pos, currentPhrase)
                }
            }
            holder.textPhrase.setOnClickListener(playClick)
            holder.itemView.setOnClickListener(playClick)
            holder.iconAdd.setOnClickListener(null)

            holder.iconDelete.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val audioPath = prefs.getString("phrase_audio_$pos", null)
                prefs.edit()
                    .remove("phrase_$pos")
                    .remove("phrase_audio_$pos")
                    .apply()

                audioPath?.let { path ->
                    val file = File(path)
                    if (file.exists()) file.delete()
                }
                notifyItemChanged(pos)
            }
        }
    }
}
