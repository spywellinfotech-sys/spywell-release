package com.spywell.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallScreeningService
import android.telecom.InCallService
import android.telecom.VideoProfile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Live phone calls handed to us by Android's Telecom framework (only when RedLine is the default phone app). */
object CallManager {
    val calls = mutableStateListOf<Call>()
    var tick by mutableIntStateOf(0)
    var audio: CallAudioState? by mutableStateOf(null)
    var service: CallService? = null
    private val handler = Handler(Looper.getMainLooper())

    private val cb = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            tick++; service?.refreshNotification()
            if (state == Call.STATE_ACTIVE && DSet.autoRecord) service?.let { CallRecorder.start(it, numberOf(call)) }
        }
        override fun onDetailsChanged(call: Call, details: Call.Details) { tick++ }
    }

    fun add(call: Call) {
        if (!calls.contains(call)) calls.add(call)
        call.registerCallback(cb)
        tick++
    }

    fun remove(call: Call) {
        call.unregisterCallback(cb)
        calls.remove(call)
        if (calls.isEmpty()) CallRecorder.stop()
        tick++
    }

    @Suppress("DEPRECATION")
    fun stateOf(call: Call): Int = if (Build.VERSION.SDK_INT >= 31) call.details.state else call.state

    fun numberOf(call: Call): String = try { call.details?.handle?.schemeSpecificPart ?: "" } catch (e: Exception) { "" }

    fun isRinging(call: Call) = stateOf(call) == Call.STATE_RINGING

    /** The call the screen is about: a ringing one first, then any not on hold. */
    val primary: Call?
        get() {
            tick
            return calls.firstOrNull { isRinging(it) }
                ?: calls.firstOrNull { stateOf(it) != Call.STATE_HOLDING }
                ?: calls.firstOrNull()
        }

    fun others(): List<Call> { tick; val p = primary; return calls.filter { it !== p } }

    fun answer(call: Call) { try { call.answer(VideoProfile.STATE_AUDIO_ONLY) } catch (e: Exception) {} }
    fun reject(call: Call) { try { call.reject(false, null) } catch (e: Exception) {} }
    fun hangUp(call: Call) { try { call.disconnect() } catch (e: Exception) {} }
    fun hold(call: Call, on: Boolean) { try { if (on) call.hold() else call.unhold() } catch (e: Exception) {} }

    fun setMuted(m: Boolean) { try { service?.setMuted(m) } catch (e: Exception) {} }

    @Suppress("DEPRECATION")
    fun setRoute(route: Int) { try { service?.setAudioRoute(route) } catch (e: Exception) {} }

    fun dtmf(call: Call, c: Char) {
        try {
            call.playDtmfTone(c)
            handler.postDelayed({ try { call.stopDtmfTone() } catch (e: Exception) {} }, 160)
        } catch (e: Exception) {
        }
    }
}

class CallService : InCallService() {

    override fun onCreate() {
        super.onCreate()
        DSet.init(applicationContext)
        CallManager.service = this
    }

    override fun onDestroy() {
        CallManager.service = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        val number = CallManager.numberOf(call)
        val incoming = CallManager.isRinging(call)
        if (incoming && (Blocked.isBlocked(number) || (DSet.blockPrivate && digits(number).isEmpty()))) {
            CallManager.reject(call)
            return
        }
        CallManager.add(call)
        if (!incoming && DSet.autoRecord && CallManager.stateOf(call) == Call.STATE_ACTIVE) CallRecorder.start(this, number)
        @Suppress("DEPRECATION")
        CallManager.audio = callAudioState
        refreshNotification()
        if (!incoming) openUi()
    }

    override fun onCallRemoved(call: Call) {
        CallManager.remove(call)
        refreshNotification()
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        CallManager.audio = audioState
        CallManager.tick++
    }

    private fun openUi() {
        try {
            startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
    }

    private fun action(code: String, title: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            this, code.hashCode(),
            Intent(this, CallActionReceiver::class.java).setAction(code),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        @Suppress("DEPRECATION")
        return Notification.Action.Builder(0, title, pi).build()
    }

    fun refreshNotification() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            val call = CallManager.primary
            if (call == null) { nm.cancel(NOTIF_ID); return }
            nm.createNotificationChannel(NotificationChannel("incoming", "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false)
            })
            nm.createNotificationChannel(NotificationChannel("ongoing", "Ongoing call", NotificationManager.IMPORTANCE_LOW))
            val number = CallManager.numberOf(call)
            val title = ContactsRepo.nameFor(this, number) ?: number.ifBlank { "Unknown" }
            val ringing = CallManager.isRinging(call)
            val open = PendingIntent.getActivity(
                this, 1, Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val b = Notification.Builder(this, if (ringing) "incoming" else "ongoing")
                .setSmallIcon(android.R.drawable.sym_action_call)
                .setContentTitle(title)
                .setContentText(if (ringing) "Incoming call" else "Ongoing call")
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setContentIntent(open)
            if (ringing) {
                b.setFullScreenIntent(open, true)
                b.addAction(action(CallActionReceiver.DECLINE, "Decline"))
                b.addAction(action(CallActionReceiver.ANSWER, "Answer"))
            } else {
                b.addAction(action(CallActionReceiver.HANGUP, "Hang up"))
            }
            nm.notify(NOTIF_ID, b.build())
        } catch (e: Exception) {
        }
    }

    companion object { const val NOTIF_ID = 7001 }
}

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val call = CallManager.primary ?: return
        when (intent.action) {
            ANSWER -> {
                CallManager.answer(call)
                try { ctx.startActivity(Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
            }
            DECLINE -> CallManager.reject(call)
            HANGUP -> CallManager.hangUp(call)
        }
    }

    companion object {
        const val ANSWER = "com.spywell.iui.ANSWER"
        const val DECLINE = "com.spywell.iui.DECLINE"
        const val HANGUP = "com.spywell.iui.HANGUP"
    }
}

/** Blocks numbers on the blocked list (works when RedLine holds the call-screening / default phone role). */
class CallScreener : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        DSet.init(applicationContext)
        val incoming = Build.VERSION.SDK_INT < 29 || details.callDirection == Call.Details.DIRECTION_INCOMING
        val number = details.handle?.schemeSpecificPart ?: ""
        val block = incoming && (Blocked.isBlocked(number) || (DSet.blockPrivate && digits(number).isEmpty()))
        respondToCall(
            details,
            CallResponse.Builder().setDisallowCall(block).setRejectCall(block).setSkipNotification(block).build(),
        )
    }
}
