package com.spywell.mycontacts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object Actions {
    /** Copies the number to the clipboard (to paste in Truecaller, notes, anywhere). */
    fun copy(ctx: Context, number: String) {
        val n = number.trim()
        if (n.isEmpty()) return
        try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("number", n))
            Toast.makeText(ctx, "Number copy ho gaya: $n", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "Copy nahi ho paya", Toast.LENGTH_SHORT).show()
        }
    }

    /** Truecaller has no lookup API for other apps: copy the number and open Truecaller so it can be pasted in its search. */
    fun truecaller(ctx: Context, number: String) {
        val n = number.trim()
        if (n.isEmpty()) return
        try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("number", n))
        } catch (e: Exception) {
            // clipboard unavailable
        }
        val launch = ctx.packageManager.getLaunchIntentForPackage("com.truecaller")
        if (launch == null) {
            Toast.makeText(ctx, "Truecaller install nahi hai (number copy ho gaya)", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(ctx, "Number copy ho gaya — Truecaller ke search mein paste karo", Toast.LENGTH_LONG).show()
        try {
            ctx.startActivity(launch)
        } catch (e: Exception) {
            // cannot open
        }
    }

    /** Opens the dialer with the number filled in, no permission needed. */
    fun dial(ctx: Context, number: String) {
        if (number.isBlank()) return
        try {
            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number.trim()))))
        } catch (e: Exception) {
            // no dialer on this device
        }
    }

    /** Opens a WhatsApp chat with the number (the browser opens wa.me if WhatsApp is missing). */
    fun whatsapp(ctx: Context, number: String) {
        val n = Phones.forWhatsApp(number)
        if (n.isEmpty()) return
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n")))
        } catch (e: Exception) {
            // nothing can open the link
        }
    }
}
