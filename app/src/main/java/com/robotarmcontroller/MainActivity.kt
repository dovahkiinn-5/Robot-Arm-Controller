package com.robotarmcontroller.app

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.navigation.NavigationView
import com.robotarmcontroller.app.adapters.RecordingListAdapter
import com.robotarmcontroller.app.bluetooth.RecordingManager
import com.robotarmcontroller.app.data.RecordingRepository
import com.robotarmcontroller.app.data.RecordingSummary
import com.robotarmcontroller.app.fragments.DevicesFragment
import com.robotarmcontroller.app.fragments.KontrolFragment
import com.robotarmcontroller.app.fragments.TerminalFragment

/**
 * Shell utama aplikasi: mengatur navigasi antar layar Kontrol / Terminal / Devices
 * lewat drawer menu (pojok kiri atas), dan panel record/play/stop/simpan (pojok kanan atas).
 *
 * Panel record memakai [RecordingManager] (rekam & putar ulang gerakan servo lewat Bluetooth)
 * dan [RecordingRepository] (simpan rekaman ke Cloud Firestore).
 */
class MainActivity : AppCompatActivity(), NavigationView.OnNavigationItemSelectedListener, RecordingManager.Listener {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var tvScreenTitle: TextView
    private lateinit var recordBar: View
    private var isRecordBarOpen = false

    private lateinit var btnRecord: ImageButton
    private lateinit var btnPlay: ImageButton
    private lateinit var btnStop: ImageButton
    private lateinit var btnSave: ImageButton
    private lateinit var btnLoadRecordings: ImageButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        drawerLayout = findViewById(R.id.drawerLayout)
        tvScreenTitle = findViewById(R.id.tvScreenTitle)
        recordBar = findViewById(R.id.recordBar)

        val navView = findViewById<NavigationView>(R.id.navView)
        navView.setNavigationItemSelectedListener(this)
        navView.setCheckedItem(R.id.nav_kontrol)

        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        btnMenu.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        val btnRecordToggle = findViewById<ImageButton>(R.id.btnRecordToggle)
        btnRecordToggle.setOnClickListener {
            toggleRecordBar()
        }

        setupRecordBarActions()
        updateButtonsForState(RecordingManager.state)

        // Tutup drawer dulu jika terbuka saat tombol/gesture back ditekan,
        // baru serahkan ke perilaku back default (keluar activity) jika drawer sudah tertutup.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        if (savedInstanceState == null) {
            showFragment(KontrolFragment.newInstance(), getString(R.string.nav_kontrol))
        }
    }

    override fun onStart() {
        super.onStart()
        RecordingManager.addListener(this)
    }

    override fun onStop() {
        super.onStop()
        RecordingManager.removeListener(this)
    }

    override fun onNavigationItemSelected(item: android.view.MenuItem): Boolean {
        when (item.itemId) {
            R.id.nav_kontrol -> showFragment(KontrolFragment.newInstance(), getString(R.string.nav_kontrol))
            R.id.nav_terminal -> showFragment(TerminalFragment.newInstance(), getString(R.string.nav_terminal))
            R.id.nav_devices -> showFragment(DevicesFragment.newInstance(), getString(R.string.nav_devices))
        }
        item.isChecked = true
        drawerLayout.closeDrawer(GravityCompat.START)
        return true
    }

    private fun showFragment(fragment: Fragment, title: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
        tvScreenTitle.text = title
    }

    private fun toggleRecordBar() {
        isRecordBarOpen = !isRecordBarOpen
        recordBar.visibility = if (isRecordBarOpen) View.VISIBLE else View.GONE
    }

    private fun setupRecordBarActions() {
        btnRecord = findViewById(R.id.btnRecord)
        btnPlay = findViewById(R.id.btnPlay)
        btnStop = findViewById(R.id.btnStop)
        btnSave = findViewById(R.id.btnSave)

        btnRecord.setOnClickListener {
            when (RecordingManager.state) {
                RecordingManager.State.RECORDING -> {
                    val count = RecordingManager.frameCount
                    RecordingManager.stopRecording()
                    Toast.makeText(this, getString(R.string.recording_stopped, count), Toast.LENGTH_SHORT).show()
                }
                RecordingManager.State.IDLE -> RecordingManager.startRecording()
                RecordingManager.State.PLAYING -> { /* abaikan: sedang memutar */ }
            }
        }

        btnPlay.setOnClickListener {
            if (RecordingManager.frameCount == 0) {
                Toast.makeText(this, getString(R.string.no_frames_to_play), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            RecordingManager.play()
        }

        btnStop.setOnClickListener {
            when (RecordingManager.state) {
                RecordingManager.State.RECORDING -> {
                    val count = RecordingManager.frameCount
                    RecordingManager.stopRecording()
                    Toast.makeText(this, getString(R.string.recording_stopped, count), Toast.LENGTH_SHORT).show()
                }
                RecordingManager.State.PLAYING -> {
                    RecordingManager.stopPlayback()
                    Toast.makeText(this, getString(R.string.playback_stopped), Toast.LENGTH_SHORT).show()
                }
                RecordingManager.State.IDLE -> { /* tidak ada apa-apa untuk dihentikan */ }
            }
        }

        btnSave.setOnClickListener {
            if (RecordingManager.frameCount == 0) {
                Toast.makeText(this, getString(R.string.no_frames_to_save), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            showSaveDialog()
        }

        btnLoadRecordings = findViewById(R.id.btnLoadRecordings)
        btnLoadRecordings.setOnClickListener {
            showLoadRecordingsDialog()
        }
    }

    private fun showSaveDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = getString(R.string.dialog_save_hint)
            setPadding(48, 32, 48, 32)
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_save_title))
            .setView(input)
            .setPositiveButton(getString(R.string.dialog_save_positive)) { _, _ ->
                val name = input.text.toString().ifBlank { "Rekaman ${System.currentTimeMillis()}" }
                saveRecording(name)
            }
            .setNegativeButton(getString(R.string.dialog_save_negative), null)
            .show()
    }

    private fun saveRecording(name: String) {
        Toast.makeText(this, getString(R.string.saving_to_firebase), Toast.LENGTH_SHORT).show()
        RecordingRepository.save(name, RecordingManager.getFrames()) { success, idOrError ->
            runOnUiThread {
                if (success) {
                    Toast.makeText(this, getString(R.string.save_success, name), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, getString(R.string.save_failed, idOrError ?: ""), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Tampilkan daftar rekaman tersimpan di Firestore; ketuk salah satu untuk memuatnya (siap diputar). */
    private fun showLoadRecordingsDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_recording_list, null)
        val rvRecordings = dialogView.findViewById<RecyclerView>(R.id.rvRecordings)
        val progressLoading = dialogView.findViewById<ProgressBar>(R.id.progressLoading)
        val tvEmptyRecordings = dialogView.findViewById<TextView>(R.id.tvEmptyRecordings)

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_load_title))
            .setView(dialogView)
            .setNegativeButton(getString(R.string.dialog_close), null)
            .create()

        lateinit var adapter: RecordingListAdapter
        adapter = RecordingListAdapter { summary ->
            dialog.dismiss()
            loadRecordingFrames(summary)
        }
        rvRecordings.layoutManager = LinearLayoutManager(this)
        rvRecordings.adapter = adapter

        progressLoading.visibility = View.VISIBLE
        rvRecordings.visibility = View.GONE
        tvEmptyRecordings.visibility = View.GONE

        RecordingRepository.listRecordings { success, items, error ->
            runOnUiThread {
                progressLoading.visibility = View.GONE
                if (!success) {
                    tvEmptyRecordings.visibility = View.VISIBLE
                    tvEmptyRecordings.text = getString(R.string.load_recordings_failed, error ?: "")
                } else if (items.isEmpty()) {
                    tvEmptyRecordings.visibility = View.VISIBLE
                    tvEmptyRecordings.text = getString(R.string.empty_no_recordings)
                } else {
                    rvRecordings.visibility = View.VISIBLE
                    adapter.submitList(items)
                }
            }
        }

        dialog.show()
    }

    private fun loadRecordingFrames(summary: RecordingSummary) {
        Toast.makeText(this, getString(R.string.loading_recording_frames), Toast.LENGTH_SHORT).show()
        RecordingRepository.loadFrames(summary.id) { success, frames, error ->
            runOnUiThread {
                if (success) {
                    RecordingManager.loadFrames(frames)
                    Toast.makeText(
                        this,
                        getString(R.string.load_recording_success, summary.name, frames.size),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(this, getString(R.string.load_recording_failed, error ?: ""), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Aktif/nonaktifkan tombol sesuai status rekam/putar supaya tidak tumpang tindih. */
    private fun updateButtonsForState(state: RecordingManager.State) {
        btnRecord.isSelected = state == RecordingManager.State.RECORDING
        btnRecord.alpha = if (state == RecordingManager.State.PLAYING) 0.4f else 1f
        btnRecord.isEnabled = state != RecordingManager.State.PLAYING

        btnPlay.alpha = if (state == RecordingManager.State.IDLE) 1f else 0.4f
        btnPlay.isEnabled = state == RecordingManager.State.IDLE

        val isActive = state != RecordingManager.State.IDLE
        btnStop.alpha = if (isActive) 1f else 0.4f
        btnStop.isEnabled = isActive

        btnSave.alpha = if (state == RecordingManager.State.IDLE) 1f else 0.4f
        btnSave.isEnabled = state == RecordingManager.State.IDLE
    }

    // ---- RecordingManager.Listener ----
    override fun onStateChanged(state: RecordingManager.State) {
        runOnUiThread {
            updateButtonsForState(state)
            when (state) {
                RecordingManager.State.RECORDING ->
                    Toast.makeText(this, getString(R.string.recording_started), Toast.LENGTH_SHORT).show()
                RecordingManager.State.PLAYING ->
                    Toast.makeText(this, getString(R.string.playback_started), Toast.LENGTH_SHORT).show()
                RecordingManager.State.IDLE -> { /* toast berhenti/simpan ditangani di lokasi aksi masing-masing */ }
            }
        }
    }

    override fun onFrameCountChanged(count: Int) {
        // Placeholder untuk nanti kalau mau tampilkan jumlah frame di UI (mis. di banner).
    }

    override fun onPlaybackFinished() {
        runOnUiThread {
            Toast.makeText(this, getString(R.string.playback_finished), Toast.LENGTH_SHORT).show()
        }
    }
}