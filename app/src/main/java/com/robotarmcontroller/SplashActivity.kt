package com.robotarmcontroller.app

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Splash screen for Robot Arm Controller.
 *
 * Responsibilities:
 *  - Show branding (logo, app name, tagline, "from Alpha" footer) with a short entrance animation.
 *  - Request the Bluetooth runtime permissions needed to later scan/connect to the HC-05 module.
 *  - Hand off to [MainActivity] (Kontrol / Terminal / Devices navigation shell) once ready.
 */
class SplashActivity : AppCompatActivity() {

    companion object {
        private const val SPLASH_MIN_DURATION_MS = 2200L
    }

    /** On Android 12+ (S) classic Bluetooth needs BLUETOOTH_CONNECT/SCAN instead of location. */
    private val requiredBluetoothPermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val allGranted = grants.values.all { it }
            if (!allGranted) {
                Toast.makeText(this, getString(R.string.permission_rationale), Toast.LENGTH_LONG).show()
            }
            proceedToMain()
        }

    private var splashStartTime: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        splashStartTime = System.currentTimeMillis()
        playEntranceAnimation()

        Handler(Looper.getMainLooper()).postDelayed({
            ensureBluetoothPermissions()
        }, SPLASH_MIN_DURATION_MS)
    }

    private fun playEntranceAnimation() {
        val logo = findViewById<ImageView>(R.id.ivLogo)
        val title = findViewById<TextView>(R.id.tvAppName)
        val tagline = findViewById<TextView>(R.id.tvTagline)
        val footer = findViewById<TextView>(R.id.tvFooter)

        logo.alpha = 0f
        logo.scaleX = 0.6f
        logo.scaleY = 0.6f
        title.alpha = 0f
        title.translationY = 20f
        tagline.alpha = 0f
        footer.alpha = 0f

        val logoAlpha = ObjectAnimator.ofFloat(logo, "alpha", 0f, 1f).setDuration(650)
        val logoScaleX = ObjectAnimator.ofFloat(logo, "scaleX", 0.6f, 1f).setDuration(650)
        val logoScaleY = ObjectAnimator.ofFloat(logo, "scaleY", 0.6f, 1f).setDuration(650)

        val titleAlpha = ObjectAnimator.ofFloat(title, "alpha", 0f, 1f).setDuration(500).apply {
            startDelay = 350
        }
        val titleSlide = ObjectAnimator.ofFloat(title, "translationY", 20f, 0f).setDuration(500).apply {
            startDelay = 350
        }
        val taglineAlpha = ObjectAnimator.ofFloat(tagline, "alpha", 0f, 1f).setDuration(500).apply {
            startDelay = 550
        }
        val footerAlpha = ObjectAnimator.ofFloat(footer, "alpha", 0f, 1f).setDuration(600).apply {
            startDelay = 750
        }

        AnimatorSet().apply {
            interpolator = AccelerateDecelerateInterpolator()
            playTogether(logoAlpha, logoScaleX, logoScaleY, titleAlpha, titleSlide, taglineAlpha, footerAlpha)
            start()
        }
    }

    private fun ensureBluetoothPermissions() {
        val missing = requiredBluetoothPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) {
            proceedToMain()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun proceedToMain() {
        val bluetoothManager = getSystemService(BluetoothManager::class.java)
        val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter
        if (bluetoothAdapter == null) {
            Toast.makeText(this, getString(R.string.bt_not_supported), Toast.LENGTH_LONG).show()
        }

        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
