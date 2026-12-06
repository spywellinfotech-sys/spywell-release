package com.spywell.launcher

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.CallLog.Calls
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.LruCache
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/* ---------- colours for the dialer (light = white + red, dark = near-black + red) ---------- */

object DT {
    var dark by mutableStateOf(false)
    val bg: Color get() = if (dark) Color(0xFF000000) else Color(0xFFFFFFFF)
    val card: Color get() = if (dark) Color(0xFF140505) else Color(0xFFFFEBEE)
    val text: Color get() = if (dark) Color(0xFFFF4D4D) else Color(0xFFC62828)
    val sub: Color get() = if (dark) Color(0xFFE53935) else Color(0xFFE53935)
    val line: Color get() = if (dark) Color(0xFF4A1515) else Color(0xFFFFCDD2)
    val red = Color(0xFFE53935)
    val deep: Color get() = if (dark) Color(0xFFFF4D4D) else Color(0xFFC62828)
    val green = Color(0xFFE53935)
}

/* ---------- settings + blocked list (kept on the phone only) ---------- */

object DSet {
    private var sp: SharedPreferences? = null
    var theme by mutableIntStateOf(0)          // 0 auto, 1 light, 2 dark
    var dialSound by mutableStateOf(true)
    var vibrate by mutableStateOf(true)
    var sortLast by mutableStateOf(false)
    var showNumbers by mutableStateOf(true)
    var showSim by mutableStateOf(true)
    var showDuration by mutableStateOf(true)
    var defaultSim by mutableIntStateOf(-1)    // -1 = ask every time, else SIM index
    var blockPrivate by mutableStateOf(false)
    var autoRecord by mutableStateOf(false)
    val recentSearches = mutableStateListOf<String>()

    fun init(ctx: Context) {
        if (sp != null) return
        val p = ctx.applicationContext.getSharedPreferences("dialer", Context.MODE_PRIVATE)
        sp = p
        theme = p.getInt("theme", 0)
        dialSound = p.getBoolean("sound", true)
        vibrate = p.getBoolean("vibrate", true)
        sortLast = p.getBoolean("sortLast", false)
        showNumbers = p.getBoolean("showNumbers", true)
        showSim = p.getBoolean("showSim", true)
        showDuration = p.getBoolean("showDuration", true)
        defaultSim = p.getInt("defaultSim", -1)
        blockPrivate = p.getBoolean("blockPrivate", false)
        autoRecord = p.getBoolean("autoRecord", false)
        recentSearches.clear()
        recentSearches.addAll((p.getString("searches", "") ?: "").split("\n").filter { it.isNotBlank() })
        Blocked.load(p)
    }

    fun save() {
        sp?.edit()
            ?.putInt("theme", theme)?.putBoolean("sound", dialSound)?.putBoolean("vibrate", vibrate)
            ?.putBoolean("sortLast", sortLast)?.putBoolean("showNumbers", showNumbers)
            ?.putBoolean("showSim", showSim)?.putBoolean("showDuration", showDuration)
            ?.putInt("defaultSim", defaultSim)?.putBoolean("blockPrivate", blockPrivate)?.putBoolean("autoRecord", autoRecord)
            ?.putString("searches", recentSearches.joinToString("\n"))
            ?.apply()
    }

    fun rememberSearch(q: String) {
        val s = q.trim()
        if (s.length < 2) return
        recentSearches.remove(s)
        recentSearches.add(0, s)
        while (recentSearches.size > 8) recentSearches.removeAt(recentSearches.size - 1)
        save()
    }

    fun clearSearches() { recentSearches.clear(); save() }

    internal fun prefs(): SharedPreferences? = sp
}

fun digits(s: String): String = s.filter { it.isDigit() }
fun nkey(s: String): String = digits(s).takeLast(10)

object Blocked {
    val list = mutableStateListOf<String>()
    fun load(p: SharedPreferences) {
        list.clear()
        list.addAll((p.getStringSet("blocked", emptySet()) ?: emptySet()).sorted())
    }
    private fun persist() { DSet.prefs()?.edit()?.putStringSet("blocked", list.toSet())?.apply() }
    fun isBlocked(n: String): Boolean {
        val k = nkey(n)
        return k.isNotEmpty() && list.any { nkey(it) == k }
    }
    fun add(n: String) {
        val v = n.trim()
        if (digits(v).isEmpty() || isBlocked(v)) return
        list.add(v); persist()
    }
    fun remove(n: String) {
        val k = nkey(n)
        list.removeAll { nkey(it) == k }
        persist()
    }
}

/* ---------- permissions ---------- */

object DPerm {
    fun ok(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun contacts(ctx: Context) = ok(ctx, Manifest.permission.READ_CONTACTS)
    fun callLog(ctx: Context) = ok(ctx, Manifest.permission.READ_CALL_LOG)
    fun call(ctx: Context) = ok(ctx, Manifest.permission.CALL_PHONE)

    fun all(): Array<String> {
        val l = mutableListOf(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS,
        )
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        return l.toTypedArray()
    }

    fun missingCore(ctx: Context): Boolean = !contacts(ctx) || !callLog(ctx) || !call(ctx)
}

/* ---------- contacts ---------- */

data class DContact(
    val id: Long,
    val lookup: String,
    val name: String,
    val numbers: List<String>,
    val photo: String?,
    val starred: Boolean,
)

object ContactsRepo {
    suspend fun load(ctx: Context): List<DContact> = withContext(Dispatchers.IO) {
        if (!DPerm.contacts(ctx)) return@withContext emptyList()
        class B(val id: Long, val lookup: String, val name: String, val photo: String?, val starred: Boolean) {
            val nums = LinkedHashMap<String, String>()
        }
        val map = LinkedHashMap<Long, B>()
        try {
            ctx.contentResolver.query(
                Phone.CONTENT_URI,
                arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_THUMBNAIL_URI, Phone.STARRED),
                null, null, "${Phone.DISPLAY_NAME} COLLATE NOCASE ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val b = map.getOrPut(id) {
                        B(id, c.getString(1) ?: "", c.getString(2) ?: "", c.getString(4), c.getInt(5) == 1)
                    }
                    val n = c.getString(3) ?: continue
                    val k = nkey(n).ifEmpty { n }
                    if (!b.nums.containsKey(k)) b.nums[k] = n
                }
            }
        } catch (e: Exception) {
        }
        map.values.filter { it.name.isNotBlank() }
            .map { DContact(it.id, it.lookup, it.name, it.nums.values.toList(), it.photo, it.starred) }
    }

    fun nameFor(ctx: Context, number: String): String? {
        if (number.isBlank() || !DPerm.contacts(ctx)) return null
        return try {
            ctx.contentResolver.query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null,
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) {
            null
        }
    }

    fun setStar(ctx: Context, id: Long, star: Boolean): Boolean = try {
        val cv = ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (star) 1 else 0) }
        ctx.contentResolver.update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id), cv, null, null) > 0
    } catch (e: Exception) {
        false
    }

    fun delete(ctx: Context, c: DContact): Boolean = try {
        val uri = ContactsContract.Contacts.getLookupUri(c.id, c.lookup)
        ctx.contentResolver.delete(uri, null, null) > 0
    } catch (e: Exception) {
        false
    }

    private fun rawIds(ctx: Context, contactId: Long): List<Long> {
        val out = ArrayList<Long>()
        try {
            ctx.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
                arrayOf(contactId.toString()), null,
            )?.use { while (it.moveToNext()) out.add(it.getLong(0)) }
        } catch (e: Exception) {
        }
        return out
    }

    /** Joins the contacts into one (Android keeps every number / detail). Returns true when something was joined. */
    fun merge(ctx: Context, list: List<DContact>): Boolean = try {
        val raws = list.flatMap { rawIds(ctx, it.id) }.distinct()
        if (raws.size < 2) false
        else {
            val ops = ArrayList<android.content.ContentProviderOperation>()
            for (i in 1 until raws.size) {
                ops.add(
                    android.content.ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                        .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                        .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, raws[0])
                        .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, raws[i])
                        .build()
                )
            }
            ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }
    } catch (e: Exception) {
        false
    }

    fun editIntent(c: DContact): Intent =
        Intent(Intent.ACTION_EDIT, ContactsContract.Contacts.getLookupUri(c.id, c.lookup))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun insertIntent(number: String?, name: String? = null): Intent =
        Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            if (!number.isNullOrBlank()) putExtra(ContactsContract.Intents.Insert.PHONE, number)
            if (!name.isNullOrBlank()) putExtra(ContactsContract.Intents.Insert.NAME, name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun duplicates(list: List<DContact>): List<List<DContact>> {
        val groups = ArrayList<MutableSet<DContact>>()
        fun addGroup(items: List<DContact>) {
            if (items.size < 2) return
            val hit = groups.firstOrNull { g -> items.any { it in g } }
            if (hit != null) hit.addAll(items) else groups.add(items.toMutableSet())
        }
        list.groupBy { it.name.trim().lowercase() }.values.forEach { addGroup(it) }
        val byNum = HashMap<String, MutableList<DContact>>()
        list.forEach { c -> c.numbers.map { nkey(it) }.filter { it.length >= 7 }.distinct().forEach { byNum.getOrPut(it) { mutableListOf() }.add(c) } }
        byNum.values.forEach { addGroup(it) }
        return groups.map { it.toList() }
    }

    /** T9: letters → keypad digits. Non-letters become a space. */
    fun t9(s: String): String = buildString {
        for (ch in s.lowercase()) append(
            when (ch) {
                in 'a'..'c' -> '2'; in 'd'..'f' -> '3'; in 'g'..'i' -> '4'; in 'j'..'l' -> '5'
                in 'm'..'o' -> '6'; in 'p'..'s' -> '7'; in 't'..'v' -> '8'; in 'w'..'z' -> '9'
                in '0'..'9' -> ch
                else -> ' '
            }
        )
    }

    fun matchesDigits(c: DContact, q: String): Boolean {
        if (q.isEmpty()) return false
        return t9(c.name).contains(q) || c.numbers.any { digits(it).contains(q) }
    }

    fun matchesText(c: DContact, q: String): Boolean {
        val s = q.trim()
        if (s.isEmpty()) return true
        if (c.name.contains(s, ignoreCase = true)) return true
        val d = digits(s)
        return d.isNotEmpty() && d == s && c.numbers.any { digits(it).contains(d) }
    }
}

object Photos {
    private val cache = LruCache<String, ImageBitmap>(120)
    suspend fun get(ctx: Context, uri: String): ImageBitmap? {
        cache.get(uri)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                ctx.contentResolver.openInputStream(Uri.parse(uri))?.use {
                    val bmp = android.graphics.BitmapFactory.decodeStream(it)
                    bmp?.asImageBitmap()?.also { ib -> cache.put(uri, ib) }
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}

/* ---------- call log ---------- */

data class DCall(
    val id: Long,
    val number: String,
    val type: Int,
    val date: Long,
    val duration: Long,
    val name: String?,
    val sim: String?,
)

object CallLogRepo {
    suspend fun load(ctx: Context, limit: Int = Int.MAX_VALUE): List<DCall> = withContext(Dispatchers.IO) {
        if (!DPerm.callLog(ctx)) return@withContext emptyList()
        val sims = Sims.accounts(ctx)
        val out = ArrayList<DCall>()
        try {
            ctx.contentResolver.query(
                Calls.CONTENT_URI,
                arrayOf(Calls._ID, Calls.NUMBER, Calls.TYPE, Calls.DATE, Calls.DURATION, Calls.CACHED_NAME, Calls.PHONE_ACCOUNT_ID),
                null, null, "${Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val accId = c.getString(6)
                    val idx = if (accId == null) -1 else sims.indexOfFirst { it.id == accId }
                    out.add(
                        DCall(
                            c.getLong(0), c.getString(1) ?: "", c.getInt(2), c.getLong(3), c.getLong(4),
                            c.getString(5)?.takeIf { it.isNotBlank() },
                            if (idx >= 0) "SIM ${idx + 1}" else null,
                        )
                    )
                }
            }
        } catch (e: Exception) {
        }
        out
    }

    fun delete(ctx: Context, id: Long): Boolean = try {
        ctx.contentResolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls._ID}=?", arrayOf(id.toString())) > 0
    } catch (e: Exception) {
        false
    }

    fun clear(ctx: Context): Boolean = try {
        ctx.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
        true
    } catch (e: Exception) {
        false
    }
}

/* ---------- SIMs + placing calls + default-dialer role ---------- */

object Sims {
    fun accounts(ctx: Context): List<PhoneAccountHandle> = try {
        ctx.getSystemService(TelecomManager::class.java).callCapablePhoneAccounts
    } catch (e: Exception) {
        emptyList()
    }

    fun label(ctx: Context, h: PhoneAccountHandle): String = try {
        ctx.getSystemService(TelecomManager::class.java).getPhoneAccount(h)?.label?.toString() ?: ""
    } catch (e: Exception) {
        ""
    }
}

object Dial {
    fun call(ctx: Context, number: String, account: PhoneAccountHandle? = null) {
        val n = number.trim()
        if (n.isEmpty()) return
        if (!DPerm.call(ctx)) {
            Toast.makeText(ctx, "Allow the Phone permission first", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val tm = ctx.getSystemService(TelecomManager::class.java)
            val extras = Bundle()
            if (account != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, account)
            tm.placeCall(Uri.fromParts("tel", n, null), extras)
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", n, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
                Toast.makeText(ctx, "Could not place the call", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun sms(ctx: Context, number: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(ctx, "No messaging app found", Toast.LENGTH_SHORT).show()
        }
    }

    fun whatsappPackage(ctx: Context): String? =
        listOf("com.whatsapp.w4b", "com.whatsapp").firstOrNull {
            try { ctx.packageManager.getPackageInfo(it, 0); true } catch (e: Exception) { false }
        }

    fun whatsapp(ctx: Context, number: String) {
        val pkg = whatsappPackage(ctx) ?: return
        val d = digits(number).let { if (it.length == 10) "91$it" else it }
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d")).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(ctx, "Could not open WhatsApp", Toast.LENGTH_SHORT).show()
        }
    }

    fun isDefaultDialer(ctx: Context): Boolean = try {
        ctx.getSystemService(TelecomManager::class.java).defaultDialerPackage == ctx.packageName
    } catch (e: Exception) {
        false
    }

    /** Why the system will not offer the phone-app role (null = it should be offered). */
    fun roleProblem(ctx: Context): String? {
        if (!ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return "This device has no calling (SIM / telephony) support, so Android does not allow a phone app here."
        return try {
            if (Build.VERSION.SDK_INT >= 29 && !ctx.getSystemService(RoleManager::class.java).isRoleAvailable(RoleManager.ROLE_DIALER))
                "Android says the phone-app role is not available on this phone."
            else null
        } catch (e: Exception) { null }
    }

    fun openDefaultAppsSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try { ctx.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) {}
        }
    }

    fun roleIntent(ctx: Context): Intent? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = ctx.getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_DIALER)) rm.createRequestRoleIntent(RoleManager.ROLE_DIALER) else null
        } else {
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, ctx.packageName)
        }
    } catch (e: Exception) {
        null
    }
}

/* ---------- date helpers ---------- */

fun dayStart(t: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = t
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

fun dayLabel(t: Long): String {
    val today = dayStart(System.currentTimeMillis())
    val d = dayStart(t)
    val diff = Math.round((today - d) / 86_400_000.0).toInt()
    return when {
        diff == 0 -> "Today"
        diff == 1 -> "Yesterday"
        diff == -1 -> "Tomorrow"
        else -> SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(t))
    }
}

fun timeLabel(t: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(t))
fun dateTimeLabel(t: Long): String = dayLabel(t) + ", " + timeLabel(t)
fun durLabel(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "${h}h ${m}m ${s}s" else if (m > 0) "${m}m ${s}s" else "${s}s"
}
