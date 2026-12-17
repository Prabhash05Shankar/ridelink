package com.ridelink.app.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.ridelink.app.core.CallAction
import com.ridelink.app.core.CallPort
import com.ridelink.app.core.CallStatus
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub

/**
 * Reports phone call state and answers / ends / places calls on this phone.
 *
 * Needs runtime grants: READ_PHONE_STATE (state on API 31+), ANSWER_PHONE_CALLS (answer/end),
 * CALL_PHONE (direct dial; otherwise the dialer opens prefilled). The caller number is usually
 * withheld from third-party apps on modern Android, so [Message.CallState.caller] is often null.
 */
class CallBridge(context: Context) : CallPort {
    private val ctx = context.applicationContext
    private val telephony = ctx.getSystemService(TelephonyManager::class.java)
    private val telecom = ctx.getSystemService(TelecomManager::class.java)

    private var callback: Any? = null // TelephonyCallback (31+) or PhoneStateListener

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun start() {
        if (callback != null || telephony == null) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (!granted(Manifest.permission.READ_PHONE_STATE)) {
                    Log.w(TAG, "READ_PHONE_STATE not granted; call state unavailable")
                    return
                }
                val cb = ModernCallback()
                telephony.registerTelephonyCallback(ctx.mainExecutor, cb)
                callback = cb
            } else {
                val l = LegacyListener()
                telephony.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
                callback = l
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot listen to call state", e)
        }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        val cb = callback ?: return
        callback = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && cb is TelephonyCallback) {
                telephony?.unregisterTelephonyCallback(cb)
            } else if (cb is PhoneStateListener) {
                telephony?.listen(cb, PhoneStateListener.LISTEN_NONE)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unregister failed", e)
        }
    }

    private fun report(state: Int, number: String?) {
        val status = when (state) {
            TelephonyManager.CALL_STATE_RINGING -> CallStatus.RINGING
            TelephonyManager.CALL_STATE_OFFHOOK -> CallStatus.ACTIVE
            else -> CallStatus.IDLE
        }
        RideHub.onLocalCallState(Message.CallState(status, number?.takeIf { it.isNotBlank() }))
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override fun perform(action: CallAction) {
        val tm = telecom ?: return
        if (!granted(Manifest.permission.ANSWER_PHONE_CALLS)) {
            Log.w(TAG, "ANSWER_PHONE_CALLS not granted; ignoring $action")
            return
        }
        try {
            when (action) {
                CallAction.ANSWER -> tm.acceptRingingCall()
                CallAction.REJECT, CallAction.END ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        tm.endCall()
                    } else {
                        Log.w(TAG, "endCall unavailable below API 28; ignoring $action")
                    }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Call action $action denied", e)
        }
    }

    override fun dial(number: String) {
        val uri = Uri.fromParts("tel", number, null)
        val action = if (granted(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        try {
            ctx.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: RuntimeException) { // SecurityException, ActivityNotFoundException
            Log.w(TAG, "Dial failed", e)
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

    @RequiresApi(Build.VERSION_CODES.S)
    private inner class ModernCallback : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) = report(state, null)
    }

    @Suppress("DEPRECATION")
    private inner class LegacyListener : PhoneStateListener() {
        @Deprecated("Deprecated in Java")
        override fun onCallStateChanged(state: Int, phoneNumber: String?) = report(state, phoneNumber)
    }

    private companion object { const val TAG = "CallBridge" }
}
