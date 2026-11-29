package com.spywell.mycontacts

import android.content.Context
import android.provider.ContactsContract

/**
 * Reads the contacts that are on the phone right now. Google Contacts that are synced to the phone
 * show up here too. Needs the READ_CONTACTS permission.
 */
object DeviceContacts {

    private fun isMessagingAccount(type: String): Boolean =
        type.startsWith("com.whatsapp") ||
            type.startsWith("org.telegram") ||
            type.startsWith("org.thoughtcrime") ||
            type.startsWith("com.facebook") ||
            type.startsWith("com.instagram") ||
            type.startsWith("com.truecaller") ||
            type == "com.viber.voip"

    fun read(ctx: Context): List<Contact> {
        val names = LinkedHashMap<Long, String>()
        val phones = HashMap<Long, MutableList<String>>()
        val emails = HashMap<Long, String>()

        val phoneUri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        ctx.contentResolver.query(
            phoneUri,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            null, null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val iName = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val iNum = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                if (!names.containsKey(id)) names[id] = c.getString(iName) ?: ""
                val num = Phones.clean(c.getString(iNum) ?: "")
                if (num.isNotEmpty()) {
                    val list = phones.getOrPut(id) { mutableListOf() }
                    if (list.none { Phones.key(it) == Phones.key(num) }) list.add(num)
                }
            }
        }

        val emailUri = ContactsContract.CommonDataKinds.Email.CONTENT_URI
        ctx.contentResolver.query(
            emailUri,
            arrayOf(
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.ADDRESS,
            ),
            null, null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val iAddr = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val addr = c.getString(iAddr)?.trim().orEmpty()
                if (addr.isNotEmpty() && !emails.containsKey(id)) emails[id] = addr
            }
        }

        // Which account (Google email, phone, SIM...) each contact lives in.
        val accounts = HashMap<Long, MutableSet<String>>()
        ctx.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(
                ContactsContract.RawContacts.CONTACT_ID,
                ContactsContract.RawContacts.ACCOUNT_NAME,
                ContactsContract.RawContacts.ACCOUNT_TYPE,
            ),
            ContactsContract.RawContacts.DELETED + " = 0", null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(ContactsContract.RawContacts.CONTACT_ID)
            val iAcc = c.getColumnIndexOrThrow(ContactsContract.RawContacts.ACCOUNT_NAME)
            val iType = c.getColumnIndexOrThrow(ContactsContract.RawContacts.ACCOUNT_TYPE)
            while (c.moveToNext()) {
                val type = c.getString(iType) ?: ""
                if (isMessagingAccount(type)) continue
                val accName = c.getString(iAcc) ?: ""
                val label = if (type == "com.google") accName.ifEmpty { "Google" } else accName.ifEmpty { "Phone" }
                accounts.getOrPut(c.getLong(iId)) { LinkedHashSet<String>() }.add(label)
            }
        }

        return names.map { (id, rawName) ->
            val p = phones[id].orEmpty()
            Contact(
                name = rawName.ifBlank { p.firstOrNull() ?: "" },
                phone = p.getOrElse(0) { "" },
                phone2 = p.getOrElse(1) { "" },
                email = emails[id] ?: "",
                accounts = accounts[id]?.toList() ?: emptyList(),
            )
        }.filter { it.name.isNotEmpty() }
    }
}
