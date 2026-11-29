package com.spywell.mycontacts

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A payment that an SMS says is due on a date (bill, EMI, premium, rent ...). */
data class DueItem(
    val id: String,
    val sender: String,
    val amount: String,
    val due: LocalDate,
    val snippet: String,
)

/** Finds "payment due" messages in the SMS inbox and works out the due date and amount. */
object SmsDue {
    private val trigger = Regex(
        "\\b(due|payable|pay\\s+by|last\\s+date|emi|premium|bill|overdue|outstanding|renew|renewal|installment|instalment|rent)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val skip = Regex(
        "\\botp\\b|one time password|successfully|has been (credited|debited)|was (credited|debited)|" +
            "received your payment|thank you for (your )?payment",
        RegexOption.IGNORE_CASE,
    )
    private val amountRx = Regex("(?:rs\\.?|inr|₹)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE)
    private val numericDate = Regex("(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{2,4})")
    private val isoDate = Regex("(\\d{4})-(\\d{2})-(\\d{2})")
    private val textDate = Regex(
        "(\\d{1,2})(?:st|nd|rd|th)?[\\s\\-]?(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[\\s\\-,.]*(\\d{4}|\\d{2})?",
        RegexOption.IGNORE_CASE,
    )
    private val hint = Regex("due|by|before|last date|till|until|expir|renew|on or before", RegexOption.IGNORE_CASE)
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private fun year(y: String): Int {
        val n = y.toInt()
        return if (y.length <= 2) 2000 + n else n
    }

    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? = try {
        LocalDate.of(y, m, d)
    } catch (e: Exception) {
        null
    }

    private fun dates(body: String, today: LocalDate): List<Pair<Int, LocalDate>> {
        val out = ArrayList<Pair<Int, LocalDate>>()
        isoDate.findAll(body).forEach { m ->
            safeDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
                ?.let { out.add(m.range.first to it) }
        }
        numericDate.findAll(body).forEach { m ->
            safeDate(year(m.groupValues[3]), m.groupValues[2].toInt(), m.groupValues[1].toInt())
                ?.let { out.add(m.range.first to it) }
        }
        textDate.findAll(body).forEach { m ->
            val month = months.indexOf(m.groupValues[2].lowercase()) + 1
            val day = m.groupValues[1].toInt()
            val ys = m.groupValues[3]
            val d = if (ys.isNotEmpty()) {
                safeDate(year(ys), month, day)
            } else {
                // no year in the SMS: the next time this day comes round
                safeDate(today.year, month, day)?.let { if (it < today.minusDays(30)) safeDate(today.year + 1, month, day) else it }
            }
            if (d != null) out.add(m.range.first to d)
        }
        return out
    }

    fun parse(sms: SmsEntry, today: LocalDate): DueItem? {
        val body = sms.body
        if (!trigger.containsMatchIn(body) || skip.containsMatchIn(body)) return null
        val low = today.minusDays(2)
        val high = today.plusDays(400)
        val cands = dates(body, today).filter { it.second in low..high }
        if (cands.isEmpty()) return null
        val best = cands.sortedWith(
            compareByDescending<Pair<Int, LocalDate>> {
                val ctx = body.substring(maxOf(0, it.first - 30), it.first)
                if (hint.containsMatchIn(ctx)) 1 else 0
            }.thenBy { it.second }
        ).first()
        val amount = amountRx.find(body)?.groupValues?.get(1)?.replace(",", "")?.removeSuffix(".00") ?: ""
        val sender = sms.address.trim()
        val id = "sms-" + (sender + best.second + amount).hashCode().toUInt().toString(16)
        return DueItem(id, sender, amount, best.second, body.replace(Regex("\\s+"), " ").take(160))
    }

    /** Inbox messages of the last 120 days, newest first; one item per payment. */
    fun scan(all: List<SmsEntry>, today: LocalDate): List<DueItem> {
        val since = today.minusDays(120).atStartOfDay(zone()).toInstant().toEpochMilli()
        val seen = HashSet<String>()
        val out = ArrayList<DueItem>()
        for (s in all) {
            if (s.date < since) break
            if (s.type != 1) continue
            val d = parse(s, today) ?: continue
            if (seen.add(d.id)) out.add(d)
        }
        return out.sortedBy { it.due }
    }

    fun dateLabel(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()))
}
