package com.robotarmcontroller.app.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.robotarmcontroller.app.R
import com.robotarmcontroller.app.data.RecordingSummary
import java.util.Locale

/**
 * Adapter untuk daftar rekaman tersimpan (dari Firestore) yang ditampilkan pada dialog
 * "Muat Rekaman". Tap satu item untuk memuatnya ke [RecordingManager] agar siap diputar.
 */
class RecordingListAdapter(
    private val onItemClick: (RecordingSummary) -> Unit
) : RecyclerView.Adapter<RecordingListAdapter.RecordingViewHolder>() {

    private val items = mutableListOf<RecordingSummary>()

    class RecordingViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvRecordingName)
        val tvMeta: TextView = view.findViewById(R.id.tvRecordingMeta)
    }

    fun submitList(recordings: List<RecordingSummary>) {
        items.clear()
        items.addAll(recordings)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecordingViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recording_summary, parent, false)
        return RecordingViewHolder(view)
    }

    override fun onBindViewHolder(holder: RecordingViewHolder, position: Int) {
        val item = items[position]
        holder.tvName.text = item.name
        val seconds = item.durationMs / 1000.0
        holder.tvMeta.text = String.format(Locale.getDefault(), "%d frame • %.1f detik", item.frameCount, seconds)
        holder.itemView.setOnClickListener { onItemClick(item) }
    }

    override fun getItemCount(): Int = items.size
}
