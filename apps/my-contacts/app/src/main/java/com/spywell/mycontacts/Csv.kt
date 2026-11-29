package com.spywell.mycontacts

/**
 * CSV in and out. Export writes: Name, Phone, Phone 2, Email, Note, Groups (groups separated by ;).
 * Import understands that format and also Google Contacts' CSV ("First Name", "Phone 1 - Value",
 * "E-mail 1 - Value", "Labels", ...), plus Outlook-style and simple Name/Phone files.
 */
object Csv {

    fun parse(raw: String): List<List<String>> {
        val text = raw.removePrefix("﻿")
        val firstLine = text.lineSequence().firstOrNull() ?: ""
        val delim = listOf(',', ';', '\t').maxByOrNull { d -> firstLine.count { it == d } } ?: ','

        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    sb.append(ch)
                }
            } else if (ch == '"') {
                inQuotes = true
            } else if (ch == delim) {
                row.add(sb.toString())
                sb.setLength(0)
            } else if (ch == '\r') {
                // ignore, \n ends the row
            } else if (ch == '\n') {
                row.add(sb.toString())
                sb.setLength(0)
                rows.add(row)
                row = ArrayList()
            } else {
                sb.append(ch)
            }
            i++
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) {
            row.add(sb.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    private fun esc(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else {
            s
        }

    fun export(list: List<Contact>): String {
        val sb = StringBuilder("﻿")
        sb.append("Name,Phone,Phone 2,Email,Note,Groups,Accounts\r\n")
        for (c in list) {
            val cells = listOf(c.name, c.phone, c.phone2, c.email, c.note, c.groups.joinToString(";"), c.accounts.joinToString(";"))
            sb.append(cells.joinToString(",") { esc(it) }).append("\r\n")
        }
        return sb.toString()
    }

    private val phoneHeader = Regex("""phone( \d+)? - value""")
    private val emailHeader = Regex("""e-?mail( \d+)? - value""")
    private val phoneNames = setOf(
        "phone", "mobile", "phone number", "mobile number", "phone 1", "phone 2", "phone2",
        "mobile 2", "number", "primary phone", "mobile phone", "home phone", "business phone",
    )
    private val emailNames = setOf("email", "e-mail", "email address", "e-mail address")

    /** Returns null when the file's columns are not recognised at all. */
    fun toContacts(rows: List<List<String>>): List<Contact>? {
        if (rows.size < 2) return null
        val header = rows[0].map { it.trim().lowercase() }
        fun idx(vararg names: String): Int = header.indexOfFirst { it in names }

        val iName = idx("name", "full name", "display name", "contact name", "naam")
        val iFirst = idx("first name", "given name")
        val iMiddle = idx("middle name", "additional name")
        val iLast = idx("last name", "family name")
        val iOrg = idx("organization name", "organization 1 - name", "company")
        val iNote = idx("note", "notes")
        val iGroups = idx("groups", "group", "labels", "group membership")
        val iAccounts = idx("accounts", "account")
        val phoneCols = header.indices.filter { phoneHeader.matches(header[it]) || header[it] in phoneNames }
        val emailCols = header.indices.filter { emailHeader.matches(header[it]) || header[it] in emailNames }

        if (iName < 0 && iFirst < 0 && iLast < 0 && phoneCols.isEmpty()) return null

        fun cell(r: List<String>, i: Int): String = if (i in r.indices) r[i].trim() else ""

        val out = ArrayList<Contact>()
        for (r in rows.drop(1)) {
            var name = cell(r, iName)
            if (name.isEmpty()) {
                name = listOf(cell(r, iFirst), cell(r, iMiddle), cell(r, iLast))
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
            }
            if (name.isEmpty()) name = cell(r, iOrg)

            val phones = phoneCols
                .flatMap { cell(r, it).split(":::") }
                .map { Phones.clean(it) }
                .filter { it.isNotEmpty() }
                .distinctBy { Phones.key(it) }
            val email = emailCols
                .flatMap { cell(r, it).split(":::") }
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() } ?: ""
            val groups = cell(r, iGroups)
                .split(":::", ";")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("*") }

            val accounts = cell(r, iAccounts)
                .split(":::", ";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            if (name.isEmpty() && phones.isEmpty()) continue
            out.add(
                Contact(
                    name = name.ifEmpty { phones.first() },
                    phone = phones.getOrElse(0) { "" },
                    phone2 = phones.getOrElse(1) { "" },
                    email = email,
                    note = cell(r, iNote),
                    groups = groups,
                    accounts = accounts,
                )
            )
        }
        return out
    }
}
