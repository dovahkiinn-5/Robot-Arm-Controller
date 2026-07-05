package com.robotarmcontroller.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Singleton pengelola koneksi Bluetooth Serial (SPP) ke modul HC-05 pada lengan robot.
 *
 * Dipakai bersama oleh:
 *  - KontrolFragment: mengirim perintah sudut servo
 *  - TerminalFragment (tahap berikutnya): kirim/terima data mentah
 *  - DevicesFragment (tahap berikutnya): memilih & menyambungkan perangkat berpasangan
 *
 * Semua operasi socket dijalankan di background thread. Listener dipanggil dari
 * background thread juga — pemanggil wajib pindah ke main thread sendiri saat update UI.
 */
object BluetoothLink {

    private const val TAG = "BluetoothLink"

    /** UUID standar Serial Port Profile (SPP), dipakai HC-05/HC-06. */
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    interface Listener {
        fun onConnected(deviceName: String) {}
        fun onDisconnected() {}
        fun onDataReceived(bytes: ByteArray) {}
        fun onError(message: String) {}
    }

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var outputStream: OutputStream? = null
    @Volatile private var inputStream: InputStream? = null
    @Volatile private var connectedDeviceName: String? = null
    @Volatile private var connectedDeviceAddress: String? = null
    @Volatile private var readThread: Thread? = null

    private val executor = Executors.newSingleThreadExecutor()
    private val listeners = mutableSetOf<Listener>()

    val isConnected: Boolean
        get() = socket?.isConnected == true

    val connectedName: String?
        get() = connectedDeviceName

    val connectedAddress: String?
        get() = connectedDeviceAddress

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    /** Menyambung ke [device] lewat RFCOMM/SPP. Butuh izin BLUETOOTH_CONNECT (API 31+). */
    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) {
        executor.execute {
            try {
                disconnectInternal()
                val newSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                newSocket.connect()
                socket = newSocket
                outputStream = newSocket.outputStream
                inputStream = newSocket.inputStream
                connectedDeviceName = device.name ?: device.address
                connectedDeviceAddress = device.address
                startReadLoop()
                notifyConnected(connectedDeviceName ?: "Unknown")
            } catch (e: IOException) {
                Log.e(TAG, "Gagal konek: ${e.message}")
                notifyError(e.message ?: "Gagal terhubung ke perangkat")
                disconnectInternal()
            } catch (e: SecurityException) {
                // Jaga-jaga kalau izin BLUETOOTH_CONNECT ternyata belum granted saat connect()
                // dipanggil, supaya thread background tidak crash-kan seluruh app.
                Log.e(TAG, "Izin Bluetooth belum diberikan: ${e.message}")
                notifyError("Izin Bluetooth belum diberikan")
                disconnectInternal()
            }
        }
    }

    fun disconnect() {
        executor.execute { disconnectInternal() }
    }

    private fun disconnectInternal() {
        try { readThread?.interrupt() } catch (_: Exception) {}
        try { inputStream?.close() } catch (_: Exception) {}
        try { outputStream?.close() } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        val wasConnected = socket != null
        socket = null
        outputStream = null
        inputStream = null
        connectedDeviceName = null
        connectedDeviceAddress = null
        readThread = null
        if (wasConnected) notifyDisconnected()
    }

    /** Kirim teks (mis. "90,90,90,45\n") ke Arduino. No-op kalau belum terhubung. */
    fun send(text: String) {
        val stream = outputStream
        if (stream == null) {
            notifyError("Belum terhubung ke perangkat Bluetooth")
            return
        }
        executor.execute {
            try {
                stream.write(text.toByteArray(Charsets.US_ASCII))
                stream.flush()
            } catch (e: IOException) {
                Log.e(TAG, "Gagal mengirim data: ${e.message}")
                notifyError("Koneksi terputus")
                disconnectInternal()
            }
        }
    }

    private fun startReadLoop() {
        val stream = inputStream ?: return
        val thread = Thread {
            val buffer = ByteArray(1024)
            while (!Thread.currentThread().isInterrupted) {
                try {
                    val count = stream.read(buffer)
                    if (count > 0) {
                        val data = buffer.copyOf(count)
                        listeners.forEach { it.onDataReceived(data) }
                    }
                } catch (e: IOException) {
                    notifyError("Koneksi terputus")
                    disconnectInternal()
                    break
                }
            }
        }
        thread.isDaemon = true
        thread.start()
        readThread = thread
    }

    private fun notifyConnected(name: String) {
        listeners.forEach { it.onConnected(name) }
    }

    private fun notifyDisconnected() {
        listeners.forEach { it.onDisconnected() }
    }

    private fun notifyError(message: String) {
        listeners.forEach { it.onError(message) }
    }
}