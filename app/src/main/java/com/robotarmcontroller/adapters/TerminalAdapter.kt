package com.robotarmcontroller.app.adapters

import android.graphics.Color
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.robotarmcontroller.app.R

/** Arah satu baris log pada layar Terminal. */
enum class LineDirection { TX, RX, INFO }

/** Satu baris log: teks yang ditampilkan + arahnya (menentukan warna). */
data class TerminalLine(val text: String, val direction: LineDirection)

/**
 * Adapter sederhana untuk daftar log Bluetooth Serial Terminal.
 * TX (dikirim) ditampilkan cyan, RX (diterima) putih, INFO (status koneksi) abu-abu miring.
 */
class TerminalAdapter : RecyclerView.Adapter<TerminalAdapter.LineViewHolder>() {

    private val lines = mutableListOf<TerminalLine>()

    class LineViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LineViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_terminal_line, parent, false) as TextView
        return LineViewHolder(view)
    }

    override fun onBindViewHolder(holder: LineViewHolder, position: Int) {
        val line = lines[position]
        holder.textView.text = line.text
        when (line.direction) {
            LineDirection.TX -> {
                holder.textView.setTextColor(Color.parseColor("#00E5FF"))
                holder.textView.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
            }
            LineDirection.RX -> {
                holder.textView.setTextColor(Color.parseColor("#E8EEFB"))
                holder.textView.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
            }
            LineDirection.INFO -> {
                holder.textView.setTextColor(Color.parseColor("#8FA3C7"))
                holder.textView.setTypeface(Typeface.MONOSPACE, Typeface.ITALIC)
            }
        }
    }

    override fun getItemCount(): Int = lines.size

    /** Tambah baris baru di akhir log, kembalikan posisi barunya. */
    fun addLine(line: TerminalLine): Int {
        lines.add(line)
        val position = lines.size - 1
        notifyItemInserted(position)
        return position
    }

    /**
     * Perbarui teks baris terakhir (dipakai untuk RX yang datang per-karakter sebelum newline)
     * atau tambahkan baris RX baru kalau baris terakhir bukan RX / belum ada baris sama sekali.
     */
    fun appendOrAddRx(text: String): Int {
        val lastIndex = lines.size - 1
        return if (lastIndex >= 0 && lines[lastIndex].direction == LineDirection.RX) {
            lines[lastIndex] = lines[lastIndex].copy(text = lines[lastIndex].text + text)
            notifyItemChanged(lastIndex)
            lastIndex
        } else {
            addLine(TerminalLine(text, LineDirection.RX))
        }
    }

    fun clear() {
        val size = lines.size
        lines.clear()
        notifyItemRangeRemoved(0, size)
    }
}