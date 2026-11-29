package com.spywell.mycontacts

import android.content.Context
import android.provider.CallLog
import android.provider.Telephony

data class CallEntry(
    val number: String,
    val name: String,
    val type: Int,
    val date: Long,
    val duration: Long,
)

/** type 1 = received, 2 = sent. */
data class SmsEntry(
    val address: String,
    val body: String,
    val date: Long,
    val type: Int,
)

/** Reads the phone's call log and SMS inbox/sent box, newest first. Needs READ_CALL_LOG / READ_SMS. */
object LogReader {
    private const val CALL_LIMIT = Int.MAX_VALUE
    private const val SMS_LIMIT = Int.MAX_VALUE

    fun calls(ctx: Context): List<CallEntry> {
        val out = ArrayList<CallEntry>()
        ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
            ),
            null, null, CallLog.Calls.DATE + " DESC",
        )?.use { c ->
            val iNum = c.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val iName = c.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val iType = c.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val iDate = c.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val iDur = c.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            while (c.moveToNext() && out.size < CALL_LIMIT) {
                out.add(
                    CallEntry(
                        number = c.getString(iNum) ?: "",
                        name = c.getString(iName) ?: "",
                        type = c.getInt(iType),
                        date = c.getLong(iDate),
                        duration = c.getLong(iDur),
                    )
                )
            }
        }
        return out
    }

    fun sms(ctx: Context): List<SmsEntry> {
        val out = ArrayList<SmsEntry>()
        ctx.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE,
            ),
            null, null, Telephony.Sms.DATE + " DESC",
        )?.use { c ->
            val iAddr = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val iBody = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val iDate = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val iType = c.getColumnIndexOrThrow(Telephony.Sms.TYPE)
            while (c.moveToNext() && out.size < SMS_LIMIT) {
                val type = c.getInt(iType)
                if (type != Telephony.Sms.MESSAGE_TYPE_INBOX && type != Telephony.Sms.MESSAGE_TYPE_SENT) continue
                out.add(
                    SmsEntry(
                        address = c.getString(iAddr) ?: "",
                        body = c.getString(iBody) ?: "",
                        date = c.getLong(iDate),
                        type = type,
                    )
                )
            }
        }
        return out
    }
}
