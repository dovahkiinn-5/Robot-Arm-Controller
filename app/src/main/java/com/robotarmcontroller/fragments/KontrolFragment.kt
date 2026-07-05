package com.robotarmcontroller.app.fragments

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.robotarmcontroller.app.R
import com.robotarmcontroller.app.bluetooth.BluetoothLink
import com.robotarmcontroller.app.bluetooth.RecordingManager

/**
 * Layar Kontrol: menggerakkan base, shoulder, elbow, dan gripper lengan robot lewat
 * tombol panah yang bisa di-tap (satu langkah) atau di-hold (gerak berulang, dibatasi
 * jeda antar langkah supaya tidak terjadi lonjakan arus pada servo).
 *
 * Setiap perubahan sudut langsung dikirim ke Arduino lewat [BluetoothLink] dengan format
 * "base,shoulder,elbow,gripper\n" — sama seperti yang diparsing oleh sketsa Arduino
 * (Received_Servo_Value[0..3], dipisah koma, diakhiri 0x0A).
 */
class KontrolFragment : Fragment(R.layout.fragment_kontrol), BluetoothLink.Listener {

    companion object {
        fun newInstance() = KontrolFragment()

        private const val DEFAULT_STEP_DEGREE = 3
        private const val STEP_MIN = 1
        private const val STEP_MAX = 30
        private const val REPEAT_INITIAL_DELAY_MS = 350L
        private const val REPEAT_INTERVAL_MS = 130L

        private const val ANGLE_MIN = 0
        private const val ANGLE_MAX = 180
        private const val GRIPPER_MIN = 0
        private const val GRIPPER_MAX = 90

        private const val PREFS_NAME = "robot_arm_prefs"
        private const val KEY_STEP_DEGREE = "step_degree"
    }

    /** Besar langkah (derajat) per tap/hold tick, bisa diubah lewat dialog pengaturan & tersimpan. */
    private var stepDegree = DEFAULT_STEP_DEGREE
    private lateinit var prefs: SharedPreferences

    // Target sudut servo saat ini (dikirim ke Arduino; Arduino sendiri yang menghaluskan gerakan).
    private var baseAngle = 90
    private var shoulderAngle = 90
    private var elbowAngle = 90
    private var gripperAngle = 45

    private val mainHandler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    private lateinit var ivStatusDot: ImageView
    private lateinit var tvConnectionStatus: TextView
    private lateinit var tvBaseValue: TextView
    private lateinit var tvShoulderValue: TextView
    private lateinit var tvElbowValue: TextView
    private lateinit var tvGripperValue: TextView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        stepDegree = prefs.getInt(KEY_STEP_DEGREE, DEFAULT_STEP_DEGREE)

        ivStatusDot = view.findViewById(R.id.ivStatusDot)
        tvConnectionStatus = view.findViewById(R.id.tvConnectionStatus)
        tvBaseValue = view.findViewById(R.id.tvBaseValue)
        tvShoulderValue = view.findViewById(R.id.tvShoulderValue)
        tvElbowValue = view.findViewById(R.id.tvElbowValue)
        tvGripperValue = view.findViewById(R.id.tvGripperValue)

        updateAllValueLabels()

        setupRepeatingButton(view.findViewById(R.id.btnBaseLeft)) { adjustBase(-stepDegree) }
        setupRepeatingButton(view.findViewById(R.id.btnBaseRight)) { adjustBase(stepDegree) }

        setupRepeatingButton(view.findViewById(R.id.btnGripperOpen)) { adjustGripper(stepDegree) }
        setupRepeatingButton(view.findViewById(R.id.btnGripperClose)) { adjustGripper(-stepDegree) }

        setupRepeatingButton(view.findViewById(R.id.btnShoulderUp)) { adjustShoulder(stepDegree) }
        setupRepeatingButton(view.findViewById(R.id.btnShoulderDown)) { adjustShoulder(-stepDegree) }

        setupRepeatingButton(view.findViewById(R.id.btnElbowUp)) { adjustElbow(stepDegree) }
        setupRepeatingButton(view.findViewById(R.id.btnElbowDown)) { adjustElbow(-stepDegree) }

        view.findViewById<View>(R.id.connectionBanner).setOnClickListener {
            tryAutoConnect()
        }

        view.findViewById<ImageButton>(R.id.btnStepSettings).setOnClickListener {
            showStepSettingDialog()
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
        stopRepeating()
    }

    /**
     * Sambungan otomatis sederhana: cari perangkat berpasangan bernama mengandung "HC-05",
     * fallback ke perangkat berpasangan pertama. Pemilihan device yang lebih lengkap
     * ada di DevicesFragment.
     */
    @SuppressLint("MissingPermission")
    private fun tryAutoConnect() {
        val context = context ?: return

        if (!hasBluetoothConnectPermission()) {
            tvConnectionStatus.text = getString(R.string.empty_no_permission)
            setStatusColor(Color.parseColor("#FF3B30"))
            return
        }

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter

        if (adapter == null || !adapter.isEnabled) {
            tvConnectionStatus.text = getString(R.string.bt_not_supported)
            setStatusColor(Color.parseColor("#FF3B30"))
            return
        }

        val bonded = adapter.bondedDevices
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

    /**
     * Dialog untuk mengatur besar langkah (derajat) per tap/hold tick — sebelumnya selalu +1,
     * sekarang bisa diset bebas (mis. 2, 3, 5, dst) dan tersimpan lewat SharedPreferences.
     */
    private fun showStepSettingDialog() {
        val input = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(stepDegree.toString())
            setSelection(text.length)
            setPadding(48, 32, 48, 32)
        }

        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.dialog_step_title))
            .setMessage(getString(R.string.dialog_step_message, STEP_MIN, STEP_MAX))
            .setView(input)
            .setPositiveButton(getString(R.string.dialog_step_positive)) { _, _ ->
                val newStep = input.text.toString().toIntOrNull()
                if (newStep == null || newStep < STEP_MIN || newStep > STEP_MAX) {
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.dialog_step_invalid, STEP_MIN, STEP_MAX),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    stepDegree = newStep
                    prefs.edit().putInt(KEY_STEP_DEGREE, newStep).apply()
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.dialog_step_saved, newStep),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton(getString(R.string.dialog_save_negative), null)
            .show()
    }

    // ---- Tombol tap/hold: tap = 1 langkah, hold = langkah berulang berjeda ----
    @SuppressLint("ClickableViewAccessibility")
    private fun setupRepeatingButton(button: ImageButton, onStep: () -> Unit) {
        button.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    onStep()
                    val runnable = object : Runnable {
                        override fun run() {
                            onStep()
                            mainHandler.postDelayed(this, REPEAT_INTERVAL_MS)
                        }
                    }
                    repeatRunnable = runnable
                    mainHandler.postDelayed(runnable, REPEAT_INITIAL_DELAY_MS)
                    v.isPressed = true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    stopRepeating()
                    v.isPressed = false
                    v.performClick()
                }
            }
            true
        }
    }

    private fun stopRepeating() {
        repeatRunnable?.let { mainHandler.removeCallbacks(it) }
        repeatRunnable = null
    }

    // ---- Penyesuaian sudut servo ----
    private fun adjustBase(delta: Int) {
        baseAngle = (baseAngle + delta).coerceIn(ANGLE_MIN, ANGLE_MAX)
        tvBaseValue.text = "$baseAngle\u00B0"
        sendServoCommand()
    }

    private fun adjustShoulder(delta: Int) {
        shoulderAngle = (shoulderAngle + delta).coerceIn(ANGLE_MIN, ANGLE_MAX)
        tvShoulderValue.text = "$shoulderAngle\u00B0"
        sendServoCommand()
    }

    private fun adjustElbow(delta: Int) {
        elbowAngle = (elbowAngle + delta).coerceIn(ANGLE_MIN, ANGLE_MAX)
        tvElbowValue.text = "$elbowAngle\u00B0"
        sendServoCommand()
    }

    private fun adjustGripper(delta: Int) {
        gripperAngle = (gripperAngle + delta).coerceIn(GRIPPER_MIN, GRIPPER_MAX)
        tvGripperValue.text = "$gripperAngle\u00B0"
        sendServoCommand()
    }

    private fun updateAllValueLabels() {
        tvBaseValue.text = "$baseAngle\u00B0"
        tvShoulderValue.text = "$shoulderAngle\u00B0"
        tvElbowValue.text = "$elbowAngle\u00B0"
        tvGripperValue.text = "$gripperAngle\u00B0"
    }

    /**
     * Format sesuai parser Arduino: "base,shoulder,elbow,gripper\n".
     * Tidak mengirim apa pun kalau belum terhubung (hindari exception & spam error).
     */
    private fun sendServoCommand() {
        RecordingManager.recordFrame(baseAngle, shoulderAngle, elbowAngle, gripperAngle)
        if (!BluetoothLink.isConnected) return
        val command = "$baseAngle,$shoulderAngle,$elbowAngle,$gripperAngle\n"
        BluetoothLink.send(command)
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

    // ---- BluetoothLink.Listener: dipanggil dari background thread, pindah ke main thread ----
    override fun onConnected(deviceName: String) {
        mainHandler.post {
            tvConnectionStatus.text = getString(R.string.connected_to, deviceName)
            setStatusColor(Color.parseColor("#34C759"))
        }
    }

    override fun onDisconnected() {
        mainHandler.post {
            tvConnectionStatus.text = getString(R.string.not_connected)
            setStatusColor(Color.parseColor("#FF3B30"))
        }
    }

    override fun onDataReceived(bytes: ByteArray) {
        // Layar Kontrol tidak menampilkan data mentah; itu tugas TerminalFragment nanti.
    }

    override fun onError(message: String) {
        mainHandler.post {
            tvConnectionStatus.text = message
            setStatusColor(Color.parseColor("#FF3B30"))
        }
    }
}