package com.robotarmcontroller.app.fragments

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.robotarmcontroller.app.R
import com.robotarmcontroller.app.adapters.LineDirection
import com.robotarmcontroller.app.adapters.TerminalAdapter
import com.robotarmcontroller.app.adapters.TerminalLine
import com.robotarmcontroller.app.bluetooth.BluetoothLink

/**
 * Layar Terminal: mirip Serial Bluetooth Terminal — log RX (data masuk dari Arduino)
 * dan TX (perintah yang dikirim dari HP), plus input teks bebas untuk kirim command manual.
 *
 * Data RX di-buffer sampai ketemu newline (\n) supaya satu baris log = satu baris data
 * yang utuh, sesuai gaya Serial.print/println di sketsa Arduino.
 */
class TerminalFragment : Fragment(R.layout.fragment_terminal), BluetoothLink.Listener {

    companion object {
        fun newInstance() = TerminalFragment()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val adapter = TerminalAdapter()

    /** Menampung data RX yang belum diakhiri newline. */
    private var rxBuffer = StringBuilder()

    private lateinit var ivStatusDot: ImageView
    private lateinit var tvConnectionStatus: TextView
    private lateinit var rvTerminalLog: RecyclerView
    private lateinit var etCommandInput: EditText

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ivStatusDot = view.findViewById(R.id.ivStatusDot)
        tvConnectionStatus = view.findViewById(R.id.tvConnectionStatus)
        rvTerminalLog = view.findViewById(R.id.rvTerminalLog)
        etCommandInput = view.findViewById(R.id.etCommandInput)

        rvTerminalLog.layoutManager = LinearLayoutManager(requireContext())
        rvTerminalLog.adapter = adapter

        view.findViewById<View>(R.id.connectionBanner).setOnClickListener {
            tryAutoConnect()
        }

        view.findViewById<ImageButton>(R.id.btnClearLog).setOnClickListener {
            adapter.clear()
        }

        view.findViewById<ImageButton>(R.id.btnSend).setOnClickListener {
            sendCurrentInput()
        }

        etCommandInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendCurrentInput()
                true
            } else {
                false
            }
        }
    }

    override fun onStart() {
        super.onStart()
        BluetoothLink.addListener(this)
        updateConnectionStatus()
        if (!BluetoothLink.isConnected) {
            tryAutoConnect()
        }
    }

    override fun onStop() {
        super.onStop()
        BluetoothLink.removeListener(this)
        // Koneksi Bluetooth sengaja TIDAK diputus di sini, supaya tetap tersambung
        // saat pindah ke layar Kontrol/Devices.
    }

    private fun sendCurrentInput() {
        val text = etCommandInput.text.toString()
        if (text.isBlank()) return

        if (!BluetoothLink.isConnected) {
            Toast.makeText(requireContext(), getString(R.string.terminal_send_failed), Toast.LENGTH_SHORT).show()
            return
        }

        BluetoothLink.send("$text\n")
        addLineAndScroll(TerminalLine(text, LineDirection.TX))
        etCommandInput.setText("")
    }

    /** Sambungan otomatis sederhana ke device berpasangan (sama seperti di KontrolFragment). */
    @SuppressLint("MissingPermission")
    private fun tryAutoConnect() {
        val context = context ?: return

        if (!hasBluetoothConnectPermission()) {
            tvConnectionStatus.text = getString(R.string.empty_no_permission)
            setStatusColor(Color.parseColor("#FF3B30"))
            return
        }

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapterBt: BluetoothAdapter? = btManager?.adapter

        if (adapterBt == null || !adapterBt.isEnabled) {
            tvConnectionStatus.text = getString(R.string.bt_not_supported)
            setStatusColor(Color.parseColor("#FF3B30"))
            return
        }

        val bonded = adapterBt.bondedDevices
        val target = bonded.firstOrNull { it.name?.contains("HC-05", ignoreCase = true) == true }
            ?: bonded.firstOrNull()

        if (target == null) {
            tvConnectionStatus.text = getString(R.string.no_paired_device)
            setStatusColor(Color.parseColor("#FF3B30"))
            return
        }

        tvConnectionStatus.text = getString(R.string.connecting_to, target.name ?: target.address)
        setStatusColor(Color.parseColor("#FF7A29"))
        BluetoothLink.connect(target)
    }

    /**
     * Cek izin BLUETOOTH_CONNECT yang SEBENARNYA (bukan cuma @SuppressLint).
     * Wajib di Android 12+ (API 31+); di bawah itu, membaca bondedDevices tidak butuh izin ini.
     */
    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context ?: return false,
                android.Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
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

    private fun addLineAndScroll(line: TerminalLine) {
        val position = adapter.addLine(line)
        rvTerminalLog.scrollToPosition(position)
    }

    // ---- BluetoothLink.Listener: dipanggil dari background thread ----
    override fun onConnected(deviceName: String) {
        mainHandler.post {
            tvConnectionStatus.text = getString(R.string.connected_to, deviceName)
            setStatusColor(Color.parseColor("#34C759"))
            addLineAndScroll(
                TerminalLine(getString(R.string.terminal_connected_info, deviceName), LineDirection.INFO)
            )
        }
    }

    override fun onDisconnected() {
        mainHandler.post {
            tvConnectionStatus.text = getString(R.string.not_connected)
            setStatusColor(Color.parseColor("#FF3B30"))
            rxBuffer = StringBuilder()
            addLineAndScroll(TerminalLine(getString(R.string.terminal_disconnected_info), LineDirection.INFO))
        }
    }

    override fun onDataReceived(bytes: ByteArray) {
        val decoded = String(bytes, Charsets.US_ASCII)
        mainHandler.post {
            rxBuffer.append(decoded)
            var newlineIndex = rxBuffer.indexOf("\n")
            while (newlineIndex >= 0) {
                val rawLine = rxBuffer.substring(0, newlineIndex).removeSuffix("\r")
                if (rawLine.isNotEmpty()) {
                    addLineAndScroll(TerminalLine(rawLine, LineDirection.RX))
                }
                rxBuffer.delete(0, newlineIndex + 1)
                newlineIndex = rxBuffer.indexOf("\n")
            }
        }
    }

    override fun onError(message: String) {
        mainHandler.post {
            tvConnectionStatus.text = message
            setStatusColor(Color.parseColor("#FF3B30"))
            addLineAndScroll(TerminalLine(message, LineDirection.INFO))
        }
    }
}