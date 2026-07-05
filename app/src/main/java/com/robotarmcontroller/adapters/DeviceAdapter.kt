package com.robotarmcontroller.app.adapters

import android.bluetooth.BluetoothDevice
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.robotarmcontroller.app.R

/** Wrapper ringan untuk satu perangkat berpasangan yang ditampilkan di daftar. */
data class PairedDevice(
    val device: BluetoothDevice,
    val name: String,
    val address: String
)

private enum class ChipState { IDLE, CONNECTING, CONNECTED }

/**
 * Adapter untuk daftar perangkat Bluetooth berpasangan pada DevicesFragment.
 * Menampilkan chip status (SAMBUNG / MENGHUBUNGKAN / TERHUBUNG) per item.
 */
class DeviceAdapter(
    private val onDeviceClick: (PairedDevice) -> Unit
) : RecyclerView.Adapter<DeviceAdapter.DeviceViewHolder>() {

    private val items = mutableListOf<PairedDevice>()
    private var connectedAddress: String? = null
    private var connectingAddress: String? = null

    class DeviceViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvDeviceName)
        val tvAddress: TextView = view.findViewById(R.id.tvDeviceAddress)
        val tvStatus: TextView = view.findViewById(R.id.tvDeviceStatus)
    }

    fun submitList(devices: List<PairedDevice>) {
        items.clear()
        items.addAll(devices)
        notifyDataSetChanged()
    }

    fun setConnectedAddress(address: String?) {
        connectedAddress = address
        notifyDataSetChanged()
    }

    fun setConnectingAddress(address: String?) {
        connectingAddress = address
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_device, parent, false)
        return DeviceViewHolder(view)
    }

    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        val item = items[position]
        holder.tvName.text = item.name
        holder.tvAddress.text = item.address

        val state = when {
            item.address == connectedAddress -> ChipState.CONNECTED
            item.address == connectingAddress -> ChipState.CONNECTING
            else -> ChipState.IDLE
        }

        when (state) {
            ChipState.CONNECTED -> {
                holder.tvStatus.text = holder.itemView.context.getString(R.string.chip_connected)
                holder.tvStatus.setTextColor(Color.parseColor("#34C759"))
            }
            ChipState.CONNECTING -> {
                holder.tvStatus.text = holder.itemView.context.getString(R.string.chip_connecting)
                holder.tvStatus.setTextColor(Color.parseColor("#FF7A29"))
            }
            ChipState.IDLE -> {
                holder.tvStatus.text = holder.itemView.context.getString(R.string.chip_tap_connect)
                holder.tvStatus.setTextColor(Color.parseColor("#8FA3C7"))
            }
        }

        holder.itemView.setOnClickListener { onDeviceClick(item) }
    }

    override fun getItemCount(): Int = items.size
}