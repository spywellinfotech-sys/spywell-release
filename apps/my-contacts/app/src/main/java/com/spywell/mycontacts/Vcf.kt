package com.spywell.mycontacts

import java.net.URLDecoder

/** Reads .vcf (vCard 2.1 / 3.0 / 4.0) files: name, up to two phone numbers, email and note. */
object Vcf {
    private fun unfold(text: String): List<String> {
        val raw = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<String>()
        var i = 0
        while (i < raw.size) {
            var line = raw[i]
            i++
            // vCard 2.1 quoted-printable values continue on the next line after a trailing "="
            while (line.contains("QUOTED-PRINTABLE", ignoreCase = true) && line.endsWith("=") && i < raw.size) {
                line = line.dropLast(1) + raw[i]
                i++
            }
            // vCard 3.0 / 4.0 folding: continuation lines start with a space or a tab
            while (i < raw.size && raw[i].isNotEmpty() && (raw[i][0] == ' ' || raw[i][0] == '\t')) {
                line += raw[i].substring(1)
                i++
            }
            out.add(line)
        }
        return out
    }

    private fun decodeQp(value: String, charset: String): String {
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '=' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3)
                val n = hex.toIntOrNull(16)
                if (n != null) {
                    bytes.write(n)
                    i += 3
                    continue
                }
            }
            bytes.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return try {
            String(bytes.toByteArray(), charset(charset))
        } catch (e: Exception) {
            String(bytes.toByteArray(), Charsets.UTF_8)
        }
    }

    private fun unescape(s: String): String =
        s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    fun parse(text: String): List<Contact> {
        val result = ArrayList<Contact>()
        var inCard = false
        var fn = ""
        var n = ""
        val phones = ArrayList<String>()
        var email = ""
        var note = ""

        for (line in unfold(text.removePrefix("﻿"))) {
            val upper = line.uppercase()
            if (upper.startsWith("BEGIN:VCARD")) {
                inCard = true
                fn = ""; n = ""; email = ""; note = ""
                phones.clear()
                continue
            }
            if (upper.startsWith("END:VCARD")) {
                if (inCard) {
                    val name = fn.ifBlank { n }.trim()
                    val p1 = phones.getOrElse(0) { "" }
                    val p2 = phones.getOrElse(1) { "" }
                    if (name.isNotEmpty() || p1.isNotEmpty()) {
                        result.add(
                            Contact(
                                name = name.ifEmpty { p1 },
                                phone = p1,
                                phone2 = p2,
                                email = email.trim(),
                                note = note.trim(),
                            )
                        )
                    }
                }
                inCard = false
                continue
            }
            if (!inCard) continue
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val head = line.substring(0, colon)
            var value = line.substring(colon + 1)
            val parts = head.split(';')
            val prop = parts[0].substringAfterLast('.').uppercase() // drops "item1." group prefixes
            val params = parts.drop(1).joinToString(";").uppercase()
            if (params.contains("QUOTED-PRINTABLE")) {
                val cs = Regex("CHARSET=([A-Z0-9_-]+)").find(params)?.groupValues?.get(1) ?: "UTF-8"
                value = decodeQp(value, cs)
            }
            when (prop) {
                "FN" -> fn = unescape(value)
                "N" -> {
                    val f = value.split(';').map { unescape(it).trim() }
                    // N is family;given;additional;prefix;suffix
                    n = listOf(f.getOrElse(3) { "" }, f.getOrElse(1) { "" }, f.getOrElse(2) { "" }, f.getOrElse(0) { "" })
                        .filter { it.isNotEmpty() }.joinToString(" ")
                }
                "TEL" -> {
                    val num = Phones.clean(value.removePrefix("tel:").removePrefix("TEL:"))
                    if (num.isNotEmpty() && num !in phones) phones.add(num)
                }
                "EMAIL" -> if (email.isEmpty()) email = unescape(value)
                "NOTE" -> note = unescape(value)
            }
        }
        return result
    }
}
