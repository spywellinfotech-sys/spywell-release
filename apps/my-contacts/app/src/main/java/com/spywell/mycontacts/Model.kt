package com.spywell.mycontacts

import java.util.UUID

data class Contact(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phone: String = "",
    val phone2: String = "",
    val email: String = "",
    val note: String = "",
    val groups: List<String> = emptyList(),
    /** Google / phone accounts this contact came from (empty = added by hand in the app). */
    val accounts: List<String> = emptyList(),
)

/** Numbers that identify the same person: last 10 digits of each phone. */
fun Contact.keys(): List<String> =
    listOf(phone, phone2).map { Phones.key(it) }.filter { it.length >= 5 }

object Phones {
    fun digits(s: String): String = s.filter { it.isDigit() }

    /** Keeps a leading + and the digits, drops spaces, dashes and brackets. */
    fun clean(s: String): String {
        val t = s.trim()
        val d = digits(t)
        if (d.isEmpty()) return ""
        return if (t.startsWith("+")) "+$d" else d
    }

    /** Last 10 digits, so +91 98765 43210 and 098765 43210 match. */
    fun key(s: String): String {
        val d = digits(s)
        return if (d.length > 10) d.takeLast(10) else d
    }

    /** Number in the form wa.me wants: country code + digits, no plus. 10-digit numbers are treated as Indian. */
    fun forWhatsApp(raw: String): String {
        val t = raw.trim()
        var d = digits(t)
        if (d.isEmpty()) return ""
        if (t.startsWith("+")) return d
        if (d.startsWith("00")) return d.drop(2)
        if (d.length == 11 && d.startsWith("0")) d = d.drop(1)
        return if (d.length == 10) "91$d" else d
    }
}
