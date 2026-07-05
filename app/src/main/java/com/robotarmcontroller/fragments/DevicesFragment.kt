package com.robotarmcontroller.app.fragments

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.robotarmcontroller.app.R
import com.robotarmcontroller.app.adapters.DeviceAdapter
import com.robotarmcontroller.app.adapters.PairedDevice
import com.robotarmcontroller.app.bluetooth.BluetoothLink

/**
 * Layar Devices: menampilkan perangkat Bluetooth yang sudah berpasangan (bonded) di HP,
 * memungkinkan menyambung ke salah satunya, dan pintasan ke Pengaturan Bluetooth sistem
 * untuk memasangkan perangkat baru (pairing tetap dilakukan lewat sistem, bukan di app ini).
 */
class DevicesFragment : Fragment(R.layout.fragment_devices), BluetoothLink.Listener {

    companion object {
        fun newInstance() = DevicesFragment()
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var adapter: DeviceAdapter
    private lateinit var rvDevices: RecyclerView
    private lateinit var emptyStateContainer: View
    private lateinit var tvEmptyMessage: TextView
    private lateinit var btnRequestPermission: TextView
    private lateinit var ivStatusDot: ImageView
    private lateinit var tvConnectionStatus: TextView

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                loadBondedDevices()
            } else {
                Toast.makeText(requireContext(), getString(R.string.empty_no_permission), Toast.LENGTH_SHORT).show()
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ivStatusDot = view.findViewById(R.id.ivStatusDot)
        tvConnectionStatus = view.findViewById(R.id.tvConnectionStatus)
        rvDevices = view.findViewById(R.id.rvDevices)
        emptyStateContainer = view.findViewById(R.id.emptyStateContainer)
        tvEmptyMessage = view.findViewById(R.id.tvEmptyMessage)
        btnRequestPermission = view.findViewById(R.id.btnRequestPermission)

        adapter = DeviceAdapter { pairedDevice -> onDeviceClicked(pairedDevice) }
        rvDevices.layoutManager = LinearLayoutManager(requireContext())
        rvDevices.adapter = adapter

        view.findViewById<ImageButton>(R.id.btnRefresh).setOnClickListener {
            loadBondedDevices()
        }

        btnRequestPermission.setOnClickListener {
            requestPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }

        view.findViewById<TextView>(R.id.btnOpenBtSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
    }

    override fun onStart() {
        super.onStart()
        BluetoothLink.addListener(this)
        updateConnectionStatus()
        loadBondedDevices()
    }

    override fun onStop() {
        super.onStop()
        BluetoothLink.removeListener(this)
        // Koneksi Bluetooth sengaja TIDAK diputus di sini, supaya tetap tersambung
        // saat pindah ke layar Kontrol/Terminal.
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    private fun loadBondedDevices() {
        if (!hasBluetoothConnectPermission()) {
            showEmptyState(getString(R.string.empty_no_permission), showPermissionButton = true)
            return
        }

        val btManager = requireContext().getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val bluetoothAdapter: BluetoothAdapter? = btManager?.adapter

        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            showEmptyState(getString(R.string.bt_not_supported), showPermissionButton = false)
            return
        }

        val bonded = bluetoothAdapter.bondedDevices
            ?.map { PairedDevice(it, it.name ?: it.address, it.address) }
            ?.sortedBy { it.name }
            ?: emptyList()

        if (bonded.isEmpty()) {
            showEmptyState(getString(R.string.empty_no_devices), showPermissionButton = false)
        } else {
            rvDevices.visibility = View.VISIBLE
            emptyStateContainer.visibility = View.GONE
            adapter.submitList(bonded)
            adapter.setConnectedAddress(if (BluetoothLink.isConnected) BluetoothLink.connectedAddress else null)
        }
    }

    private fun showEmptyState(message: String, showPermissionButton: Boolean) {
        rvDevices.visibility = View.GONE
        emptyStateContainer.visibility = View.VISIBLE
        tvEmptyMessage.text = message
        btnRequestPermission.visibility = if (showPermissionButton) View.VISIBLE else View.GONE
    }

    private fun onDeviceClicked(item: PairedDevice) {
        if (item.address == BluetoothLink.connectedAddress) {
            Toast.makeText(requireContext(), getString(R.string.toast_already_connected), Toast.LENGTH_SHORT).show()
            return
        }
        adapter.setConnectingAddress(item.address)
        tvConnectionStatus.text = getString(R.string.connecting_to, item.name)
        setStatusColor(Color.parseColor("#FF7A29"))
        BluetoothLink.connect(item.device)
    }

    private fun updateConnectionStatus() {
        if (BluetoothLink.isConnected) {
            tvConnectionStatus.text = getString(R.string.connected_to, BluetoothLink.connectedName ?: "")
            setStatusColor(Color.parseColor("#34C759"))
        } else {
            tvConnectionStatus.text = getString(R.string.not_connected)
            setStatusColor(Color.parseColor("#FF3B30"))
        }
    }

    private fun setStatusColor(color: Int) {
        ivStatusDot.setColorFilter(color)
    }

    // ---- BluetoothLink.Listener: dipanggil dari background thread ----
    override fun onConnected(deviceName: String) {
        mainHandler.post {
            tvConnectionStatus.text = getString(R.string.connected_to, deviceName)
            setStatusColor(Color.parseColor("#34C759"))
            adapter.setConnectingAddress(null)
            adapter.setConnectedAddress(BluetoothLink.connectedAddress)
        }
    }

    override fun onDisconnected() {
        mainHandler.post {
            tvConnectionStatus.text = getString(R.string.not_connected)
            setStatusColor(Color.parseColor("#FF3B30"))
            adapter.setConnectingAddress(null)
            adapter.setConnectedAddress(null)
        }
    }

    override fun onDataReceived(bytes: ByteArray) {
        // Layar Devices tidak menampilkan data mentah; itu tugas TerminalFragment.
    }

    override fun onError(message: String) {
        mainHandler.post {
            tvConnectionStatus.text = message
            setStatusColor(Color.parseColor("#FF3B30"))
            adapter.setConnectingAddress(null)
        }
    }
}