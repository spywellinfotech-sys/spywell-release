package com.spywell.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Parental control state. The parent opens the locked folder with a fingerprint (the phone's own
 * pattern / PIN is NOT accepted). A separate recovery PIN exists only for the case the fingerprint
 * sensor fails. Everything is stored locally on the phone.
 */
object KidMode {
    private lateinit var prefs: SharedPreferences

    var enabled by mutableStateOf(false)
        private set
    var sessionUntil by mutableLongStateOf(0L)
        private set
    var allowed by mutableStateOf<Set<String>>(emptySet())
        private set
    var sessionMinutes by mutableStateOf(10)
        private set

    private var failCount = 0
    private var lockoutUntil = 0L

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("kid", Context.MODE_PRIVATE)
        enabled = prefs.getBoolean("enabled", false)
        sessionUntil = prefs.getLong("session", 0L)
        allowed = prefs.getStringSet("allowed", emptySet()) ?: emptySet()
        sessionMinutes = prefs.getInt("minutes", 10)
    }

    /** True while kid restrictions apply (enabled and no parent session running). */
    fun isLocked(): Boolean = enabled && System.currentTimeMillis() >= sessionUntil

    fun isAllowed(pkg: String): Boolean = pkg in allowed

    fun turn(on: Boolean) {
        enabled = on
        sessionUntil = 0L
        prefs.edit().putBoolean("enabled", on).putLong("session", 0L).apply()
    }

    fun startSession() {
        sessionUntil = System.currentTimeMillis() + sessionMinutes * 60_000L
        prefs.edit().putLong("session", sessionUntil).apply()
    }

    fun lockNow() {
        sessionUntil = 0L
        prefs.edit().putLong("session", 0L).apply()
    }

    fun chooseMinutes(m: Int) {
        sessionMinutes = m
        prefs.edit().putInt("minutes", m).apply()
    }

    fun setAllowed(pkg: String, on: Boolean) {
        allowed = if (on) allowed + pkg else allowed - pkg
        prefs.edit().putStringSet("allowed", allowed).apply()
    }

    fun setAllowedAll(pkgs: Set<String>) {
        allowed = pkgs
        prefs.edit().putStringSet("allowed", pkgs).apply()
    }

    // ---- recovery PIN (salted SHA-256) ------------------------------------

    fun hasPin(): Boolean = prefs.getString("pin_hash", null) != null

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        prefs.edit().putString("pin_salt", salt).putString("pin_hash", hash(salt, pin)).apply()
    }

    fun lockoutLeftSec(): Int {
        val left = lockoutUntil - System.currentTimeMillis()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    /** Checks the recovery PIN; 5 wrong tries lock the pad for 60 seconds. */
    fun tryPin(pin: String): Boolean {
        if (lockoutLeftSec() > 0) return false
        val salt = prefs.getString("pin_salt", null) ?: return false
        val ok = hash(salt, pin) == prefs.getString("pin_hash", null)
        if (ok) {
            failCount = 0
        } else {
            failCount++
            if (failCount >= 5) {
                failCount = 0
                lockoutUntil = System.currentTimeMillis() + 60_000L
            }
        }
        return ok
    }

    // ---- default allowed apps ----------------------------------------------

    /** Basic phone apps: Dialer, Contacts, Messages, Camera, Gallery, Clock, Calculator. */
    fun defaultAllowed(ctx: Context, apps: List<AppEntry>): Set<String> {
        val pm = ctx.packageManager
        val out = mutableSetOf<String>()
        fun add(i: Intent) {
            try {
                val pkg = pm.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo?.packageName ?: return
                if (apps.any { it.pkg == pkg }) out.add(pkg)
            } catch (e: Exception) {
            }
        }
        add(Intent(Intent.ACTION_DIAL))
        add(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        add(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        add(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
        add(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR))
        add(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY))
        add(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        return out
    }
}

/** Fingerprint check. Uses only biometrics: the phone's pattern / PIN / password is never accepted. */
object Biometric {
    fun available(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val bm = ctx.getSystemService(BiometricManager::class.java)
                bm != null && bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                true
            }
        } catch (e: Throwable) {
            false
        }
    }

    fun prompt(ctx: Context, title: String, subtitle: String, onResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < 28) {
            onResult(false)
            return
        }
        promptApi28(ctx, title, subtitle, onResult)
    }

    @RequiresApi(28)
    @SuppressLint("MissingPermission")
    private fun promptApi28(ctx: Context, title: String, subtitle: String, onResult: (Boolean) -> Unit) {
        var done = false
        fun finish(ok: Boolean) {
            if (done) return
            done = true
            onResult(ok)
        }
        val executor = ContextCompat.getMainExecutor(ctx)
        try {
            val prompt = BiometricPrompt.Builder(ctx)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton("Cancel", executor) { _, _ -> finish(false) }
                .build()
            prompt.authenticate(
                CancellationSignal(),
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        finish(true)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        finish(false)
                    }
                },
            )
        } catch (e: Exception) {
            finish(false)
        }
    }
}
