package com.suhub.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** App lock state: locks on start and on return after the chosen timeout. Off by default. */
object AppLock {
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked

    @Volatile
    private var backgroundAt = 0L

    fun isEnabled(context: Context): Boolean =
        Prefs.appLockEnabled(context) &&
            Prefs.appLockHash(context).isNotEmpty() &&
            Prefs.appLockSalt(context).isNotEmpty()

    fun init(context: Context) {
        backgroundAt = 0L
        _locked.value = isEnabled(context)
    }

    fun onBackground(context: Context) {
        if (isEnabled(context)) backgroundAt = System.currentTimeMillis()
    }

    fun onForeground(context: Context) {
        if (!isEnabled(context)) {
            _locked.value = false
            backgroundAt = 0L
            return
        }
        val since = backgroundAt
        backgroundAt = 0L
        if (since == 0L) return
        val timeoutMs = Prefs.appLockTimeoutSec(context) * 1000L
        if (System.currentTimeMillis() - since >= timeoutMs) _locked.value = true
    }

    fun setPin(context: Context, pin: String): Boolean {
        if (!LockPin.validPin(pin)) return false
        val salt = LockPin.newSalt()
        val hash = LockPin.hash(pin, salt)
        Prefs.setAppLockPin(context, salt, hash)
        Prefs.setAppLockEnabled(context, true)
        _locked.value = false
        backgroundAt = 0L
        return true
    }

    fun changePin(context: Context, current: String, next: String): Boolean {
        if (!unlock(context, current)) return false
        return setPin(context, next)
    }

    fun disable(context: Context, pin: String): Boolean {
        if (!unlock(context, pin)) return false
        Prefs.setAppLockEnabled(context, false)
        Prefs.setAppLockPin(context, "", "")
        _locked.value = false
        return true
    }

    fun unlock(context: Context, pin: String): Boolean {
        val ok = LockPin.verify(pin, Prefs.appLockSalt(context), Prefs.appLockHash(context))
        if (ok) {
            _locked.value = false
            backgroundAt = 0L
        }
        return ok
    }

    fun unlockWithBiometric() {
        _locked.value = false
        backgroundAt = 0L
    }

    fun lockNow() {
        _locked.value = true
    }
}
