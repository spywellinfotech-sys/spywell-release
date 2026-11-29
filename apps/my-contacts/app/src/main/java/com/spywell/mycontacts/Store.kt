package com.spywell.mycontacts

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

private val DEFAULT_GROUPS = listOf("Buyer", "Supplier", "Family", "Friends")

data class ImportResult(val added: Int, val skipped: Int)

/**
 * Contacts live in the app's own file (contacts.json) with a rolling copy (contacts.bak.json),
 * so nothing here can disappear because of a phone-contacts sync problem.
 */
class ContactStore(context: Context) {
    companion object {
        @Volatile
        private var instance: ContactStore? = null

        /** One shared list for the app screens and the daily background sync. */
        fun get(ctx: Context): ContactStore =
            instance ?: synchronized(this) {
                instance ?: ContactStore(ctx.applicationContext).also { instance = it }
            }
    }

    private val syncPrefs = context.applicationContext.getSharedPreferences("followup_sync", Context.MODE_PRIVATE)
    private val dir: File = context.filesDir
    private val file = File(dir, "contacts.json")
    private val backup = File(dir, "contacts.bak.json")

    val contacts = mutableStateListOf<Contact>()
    val groups = mutableStateListOf<String>()

    init {
        if (!load(file) && !load(backup)) {
            if (file.exists()) {
                runCatching { file.copyTo(File(dir, "contacts.corrupt.json"), overwrite = true) }
            }
            groups.addAll(DEFAULT_GROUPS)
            save()
        }
    }

    private fun load(f: File): Boolean {
        if (!f.exists()) return false
        return try {
            val root = JSONObject(f.readText())
            val g = root.optJSONArray("groups") ?: JSONArray()
            val c = root.optJSONArray("contacts") ?: JSONArray()
            val groupList = (0 until g.length()).map { g.getString(it) }
            val contactList = (0 until c.length()).map { fromJson(c.getJSONObject(it)) }
            groups.clear()
            groups.addAll(groupList)
            contacts.clear()
            contacts.addAll(contactList)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun save() {
        try {
            val root = JSONObject()
            root.put("groups", JSONArray(groups.toList()))
            val arr = JSONArray()
            contacts.forEach { arr.put(toJson(it)) }
            root.put("contacts", arr)
            val tmp = File(dir, "contacts.tmp")
            tmp.writeText(root.toString())
            if (file.exists()) file.copyTo(backup, overwrite = true)
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        } catch (e: Exception) {
            // Best effort: the in-memory list stays correct and the next change saves again.
        }
    }

    private fun toJson(c: Contact): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("name", c.name)
        put("phone", c.phone)
        put("phone2", c.phone2)
        put("email", c.email)
        put("note", c.note)
        put("groups", JSONArray(c.groups))
        put("accounts", JSONArray(c.accounts))
    }

    private fun fromJson(o: JSONObject): Contact {
        val g = o.optJSONArray("groups")
        val a = o.optJSONArray("accounts")
        return Contact(
            id = o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            name = o.optString("name"),
            phone = o.optString("phone"),
            phone2 = o.optString("phone2"),
            email = o.optString("email"),
            note = o.optString("note"),
            groups = if (g == null) emptyList() else (0 until g.length()).map { g.getString(it) },
            accounts = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) },
        )
    }

    /** Numbers of contacts deleted in the app; the daily phone sync does not add them back. */
    fun deletedKeys(): Set<String> = HashSet(syncPrefs.getStringSet("deleted", emptySet()) ?: emptySet())

    private fun rememberDeleted(gone: List<Contact>) {
        val s = deletedKeys().toMutableSet()
        gone.forEach { s.addAll(it.keys()) }
        syncPrefs.edit().putStringSet("deleted", s).apply()
    }

    private fun forgetDeleted(c: Contact) {
        val k = c.keys()
        if (k.isEmpty()) return
        val s = deletedKeys().toMutableSet()
        if (s.removeAll(k.toSet())) syncPrefs.edit().putStringSet("deleted", s).apply()
    }

    fun upsert(c: Contact) {
        forgetDeleted(c)
        val i = contacts.indexOfFirst { it.id == c.id }
        if (i >= 0) contacts[i] = c else contacts.add(c)
        save()
    }

    fun delete(id: String) {
        rememberDeleted(contacts.filter { it.id == id })
        contacts.removeAll { it.id == id }
        save()
    }

    fun addGroup(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || groups.any { it.equals(n, ignoreCase = true) }) return false
        groups.add(n)
        save()
        return true
    }

    fun deleteGroup(name: String) {
        groups.remove(name)
        for (i in contacts.indices) {
            val c = contacts[i]
            if (name in c.groups) contacts[i] = c.copy(groups = c.groups - name)
        }
        save()
    }

    fun countIn(group: String): Int = contacts.count { group in it.groups }

    /** Puts the contacts in a group (the group is created if it is new). Returns how many were changed. */
    fun addToGroup(ids: Set<String>, group: String): Int {
        val g = groups.firstOrNull { it.equals(group.trim(), ignoreCase = true) } ?: group.trim().also {
            if (it.isEmpty()) return 0
            groups.add(it)
        }
        var n = 0
        for (i in contacts.indices) {
            val c = contacts[i]
            if (c.id in ids && g !in c.groups) {
                contacts[i] = c.copy(groups = c.groups + g)
                n++
            }
        }
        save()
        return n
    }

    fun removeFromGroup(ids: Set<String>, group: String): Int {
        var n = 0
        for (i in contacts.indices) {
            val c = contacts[i]
            if (c.id in ids && group in c.groups) {
                contacts[i] = c.copy(groups = c.groups - group)
                n++
            }
        }
        save()
        return n
    }

    fun renameGroup(old: String, newName: String): Boolean {
        val n = newName.trim()
        if (n.isEmpty()) return false
        if (groups.any { it != old && it.equals(n, ignoreCase = true) }) return false
        val at = groups.indexOf(old)
        if (at < 0) return false
        groups[at] = n
        for (i in contacts.indices) {
            val c = contacts[i]
            if (old in c.groups) contacts[i] = c.copy(groups = c.groups.map { if (it == old) n else it })
        }
        save()
        return true
    }

    // ---- duplicates ----

    private fun score(c: Contact): Int =
        listOf(c.name, c.phone, c.phone2, c.email, c.note).count { it.isNotBlank() } * 10 +
            c.groups.size + c.accounts.size

    /** The fullest contact of a duplicate group (the one that is kept). */
    fun pickBest(members: List<Contact>): Contact = members.maxByOrNull { score(it) } ?: members.first()

    /** Groups of contacts that share a phone number (last 10 digits) or an email. */
    fun findDuplicates(): List<List<Contact>> {
        val list = contacts.toList()
        val parent = IntArray(list.size) { it }
        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) root = parent[root]
            var cur = x
            while (parent[cur] != root) {
                val next = parent[cur]
                parent[cur] = root
                cur = next
            }
            return root
        }
        val seen = HashMap<String, Int>()
        list.forEachIndexed { i, c ->
            val ids = ArrayList<String>()
            c.keys().forEach { ids.add("p:$it") }
            val mail = c.email.trim().lowercase()
            if (mail.contains("@")) ids.add("e:$mail")
            for (k in ids) {
                val j = seen[k]
                if (j == null) {
                    seen[k] = i
                } else {
                    val a = find(i)
                    val b = find(j)
                    if (a != b) parent[a] = b
                }
            }
        }
        return list.indices
            .groupBy { find(it) }
            .values
            .filter { it.size > 1 }
            .map { g -> g.map { list[it] } }
            .sortedBy { it.first().name.lowercase() }
    }

    private fun mergeContacts(members: List<Contact>): Contact {
        val primary = pickBest(members)
        val all = listOf(primary) + members.filter { it.id != primary.id }

        val phones = ArrayList<String>()
        all.flatMap { listOf(it.phone, it.phone2) }
            .filter { it.isNotBlank() }
            .forEach { p -> if (phones.none { Phones.key(it) == Phones.key(p) }) phones.add(p) }
        val emails = all.map { it.email.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        val names = all.map { it.name.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        val finalName = names.firstOrNull() ?: ""

        val notes = all.map { it.note.trim() }.filter { it.isNotEmpty() }.distinct().toMutableList()
        val otherNames = names.filter { !it.equals(finalName, ignoreCase = true) }
        if (otherNames.isNotEmpty()) notes.add("Dusre naam: " + otherNames.joinToString(", "))
        if (phones.size > 2) notes.add("Aur numbers: " + phones.drop(2).joinToString(", "))
        if (emails.size > 1) notes.add("Aur email: " + emails.drop(1).joinToString(", "))

        return primary.copy(
            name = finalName,
            phone = phones.getOrElse(0) { "" },
            phone2 = phones.getOrElse(1) { "" },
            email = emails.firstOrNull() ?: "",
            note = notes.joinToString("\n"),
            groups = all.flatMap { it.groups }.distinct(),
            accounts = all.flatMap { it.accounts }.distinct(),
        )
    }

    private fun mergeNoSave(ids: Collection<String>): Int {
        val set = ids.toSet()
        val members = contacts.filter { it.id in set }
        if (members.size < 2) return 0
        val merged = mergeContacts(members)
        val idx = contacts.indexOfFirst { it.id == merged.id }
        contacts[idx] = merged
        contacts.removeAll { it.id in set && it.id != merged.id }
        return members.size - 1
    }

    private fun deleteExtrasNoSave(ids: Collection<String>): Int {
        val set = ids.toSet()
        val members = contacts.filter { it.id in set }
        if (members.size < 2) return 0
        val keep = pickBest(members)
        val idx = contacts.indexOfFirst { it.id == keep.id }
        contacts[idx] = keep.copy(
            groups = members.flatMap { it.groups }.distinct(),
            accounts = members.flatMap { it.accounts }.distinct(),
        )
        contacts.removeAll { it.id in set && it.id != keep.id }
        return members.size - 1
    }

    /** Merges one duplicate group into a single contact. Returns how many contacts were folded away. */
    fun mergeGroup(ids: List<String>): Int {
        val n = mergeNoSave(ids)
        if (n > 0) save()
        return n
    }

    fun mergeAllDuplicates(): Int {
        var removed = 0
        for (g in findDuplicates()) removed += mergeNoSave(g.map { it.id })
        if (removed > 0) save()
        return removed
    }

    /** Keeps the fullest contact of the group and deletes the rest. */
    fun deleteExtras(ids: List<String>): Int {
        val n = deleteExtrasNoSave(ids)
        if (n > 0) save()
        return n
    }

    fun deleteAllExtras(): Int {
        var removed = 0
        for (g in findDuplicates()) removed += deleteExtrasNoSave(g.map { it.id })
        if (removed > 0) save()
        return removed
    }

    fun deleteMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        rememberDeleted(contacts.filter { it.id in ids })
        contacts.removeAll { it.id in ids }
        save()
    }

    fun accountNames(): List<String> =
        contacts.flatMap { it.accounts }.distinct().sortedBy { it.lowercase() }

    fun countInAccount(account: String): Int = contacts.count { account in it.accounts }

    /**
     * Adds new contacts. One that is already here (same phone, or same name when it has no phone)
     * is not added twice: its account and group are merged into the existing contact instead.
     */
    fun importContacts(incoming: List<Contact>, groupForAll: String?, accountForAll: String?): ImportResult {
        val keyIndex = HashMap<String, Int>()
        val nameIndex = HashMap<String, Int>()
        contacts.forEachIndexed { i, c ->
            c.keys().forEach { keyIndex.putIfAbsent(it, i) }
            nameIndex.putIfAbsent(c.name.trim().lowercase(), i)
        }
        fun canon(g: String): String {
            val existing = groups.firstOrNull { it.equals(g, ignoreCase = true) }
            if (existing != null) return existing
            groups.add(g)
            return g
        }
        val extraAccount = accountForAll?.trim().orEmpty()
        var added = 0
        var skipped = 0
        for (inc in incoming) {
            val accounts = (inc.accounts + listOfNotNull(extraAccount.ifEmpty { null })).distinct()
            val wanted = (inc.groups + listOfNotNull(groupForAll)).map { canon(it) }.distinct()
            val keys = inc.keys()
            val nameKey = inc.name.trim().lowercase()
            val at = if (keys.isNotEmpty()) keys.firstNotNullOfOrNull { keyIndex[it] } else nameIndex[nameKey]
            if (at != null) {
                val ex = contacts[at]
                contacts[at] = ex.copy(
                    accounts = (ex.accounts + accounts).distinct(),
                    groups = (ex.groups + wanted).distinct(),
                )
                keys.forEach { keyIndex.putIfAbsent(it, at) }
                skipped++
            } else {
                contacts.add(inc.copy(accounts = accounts, groups = wanted))
                val idx = contacts.lastIndex
                keys.forEach { keyIndex.putIfAbsent(it, idx) }
                nameIndex.putIfAbsent(nameKey, idx)
                added++
            }
        }
        save()
        return ImportResult(added = added, skipped = skipped)
    }
}
