package dev.jean.atvhome.chores

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.TreeMap

@Serializable
data class Housemate(
    val id: String,
    val name: String,
    /** "#RRGGBB": the person's colour on the TV and the phones. */
    val color: String = "",
)

@Serializable
enum class Cadence {
    /** Every [Chore.every] days, counted from the last time it was done (1 is every day). */
    @SerialName("every") EVERY,
    /** On the weekdays in [Chore.days]. */
    @SerialName("weekly") WEEKLY,
    /** On the first [Chore.days] weekday of the month, every [Chore.every] months from [Chore.start]. */
    @SerialName("monthly") MONTHLY,
    /** No date: done when it is needed, and the last time is shown. */
    @SerialName("needed") NEEDED,
}

@Serializable
data class Chore(
    val id: String,
    /**
     * Whose chore it is. With more than one person they take turns in this order: one date each for a
     * dated chore, and the one after whoever did it last for "every N days".
     */
    val who: List<String>,
    val title: String,
    val cadence: Cadence,
    /** [Cadence.EVERY]: days between two times. [Cadence.MONTHLY]: months between two times. */
    val every: Int = 1,
    /** Weekdays, 1 = Monday … 7 = Sunday. [Cadence.MONTHLY] uses only the first. */
    val days: List<Int> = emptyList(),
    /** [Cadence.MONTHLY]: the first month (yyyy-MM), which is also the first person's turn. */
    val start: String? = null,
    /** The day the chore (or its schedule) began: nothing before it is owed. */
    val since: String? = null,
)

/**
 * Everything that is saved. [version] is the file's format: a change that old files cannot read as
 * they are bumps it and adds a step to [ChoresStore.migrate].
 */
@Serializable
data class ChoresData(
    val version: Int = VERSION,
    val people: List<Housemate> = emptyList(),
    val chores: List<Chore> = emptyList(),
    /** chore id -> ISO date (yyyy-MM-dd) -> the person who did it. */
    val done: Map<String, Map<String, String>> = emptyMap(),
    /** Settled past months, oldest first, so later chore edits or pruning never rewrite past winnings. */
    val ledger: List<MonthLedger> = emptyList(),
) {
    companion object { const val VERSION = 1 }
}

enum class Status { DONE, TODO, LATE, MISSED }

/** One chore on one day of the calendar, and the person it is about: who did it, or whose turn it is. */
data class Entry(val date: LocalDate, val chore: Chore, val status: Status, val person: String)

/** A chore owed today by [person], owed since [since] (today when it is not late). */
data class Due(val chore: Chore, val since: LocalDate, val person: String) {
    fun lateDays(today: LocalDate): Int = ChronoUnit.DAYS.between(since, today).toInt().coerceAtLeast(0)
}

/**
 * The rules of the house's chores, with no clock and no disk: [today] always comes from the caller.
 *
 * A dated chore (weekly or monthly) is owed from its day on. Each date has a window around it, from
 * halfway since the previous date to halfway to the next, and doing the chore anywhere inside that
 * window counts for it: early on Thursday for Saturday's bathroom, or late on Monday. Once the window
 * closes the date is missed and the next one takes over. A chore "every N days" is owed N days after
 * it was last done. Whoever does it, it counts; the turn only says who is expected to.
 */
class Chores(
    data: ChoresData = ChoresData(),
    private val onChange: (ChoresData) -> Unit = {},
) {
    private var data = data

    /** Parsed done dates per chore, built on first use and dropped on every change. */
    private val parsed = HashMap<String, TreeMap<LocalDate, String>>()

    @Synchronized fun snapshot(): ChoresData = data

    @Synchronized fun person(id: String): Housemate? = data.people.firstOrNull { it.id == id }

    @Synchronized fun chore(id: String): Chore? = data.chores.firstOrNull { it.id == id }

    /** The days a chore was done, oldest first, and who did each. */
    @Synchronized
    fun history(id: String): TreeMap<LocalDate, String> = parsed.getOrPut(id) {
        TreeMap<LocalDate, String>().apply {
            data.done[id].orEmpty().forEach { (d, by) -> runCatching { LocalDate.parse(d) }.getOrNull()?.let { put(it, by) } }
        }
    }

    @Synchronized fun daysOf(id: String): Set<LocalDate> = history(id).keys

    @Synchronized fun last(id: String): LocalDate? = history(id).lastEntry()?.key

    // ---- people ----

    @Synchronized
    fun addPerson(name: String): Housemate? {
        val clean = cleanName(name) ?: return null
        if (data.people.size >= MAX_PEOPLE || data.people.any { it.name.equals(clean, ignoreCase = true) }) return null
        val id = "p${(data.people.mapNotNull { it.id.drop(1).toIntOrNull() }.maxOrNull() ?: 0) + 1}"
        val used = data.people.map { it.color.lowercase() }.toSet()
        val color = PALETTE.firstOrNull { it.lowercase() !in used } ?: PALETTE[data.people.size % PALETTE.size]
        val p = Housemate(id, clean, color)
        change(data.copy(people = data.people + p))
        return p
    }

    @Synchronized
    fun renamePerson(id: String, name: String): Boolean {
        val clean = cleanName(name) ?: return false
        if (person(id) == null || data.people.any { it.id != id && it.name.equals(clean, ignoreCase = true) }) return false
        change(data.copy(people = data.people.map { if (it.id == id) it.copy(name = clean) else it }))
        return true
    }

    /**
     * Takes a person out of the house and out of every turn they share. Refused while a chore is theirs
     * alone: it has to go to someone else (or be removed) first, so no chore is left without anyone.
     */
    @Synchronized
    fun removePerson(id: String): Boolean {
        if (person(id) == null || data.chores.any { it.who == listOf(id) }) return false
        change(data.copy(people = data.people.filter { it.id != id }, chores = data.chores.map { c -> if (id in c.who) c.copy(who = c.who - id) else c }))
        return true
    }

    private fun cleanName(name: String) = name.trim().replace(Regex("\\s+"), " ").take(NAME_MAX).takeIf { it.isNotEmpty() }

    // ---- check-ins ----

    /**
     * [by] did (or, with [done] false, did not do) a chore on [date]. Only today and the [EDIT_DAYS]
     * before are allowed (the last [GRACE_DAYS] are offered as \"forgot to tick\", older ones are edited by hand). Returns false when refused. Days older than [KEEP_DAYS] are forgotten here,
     * except each chore's last one, so the file stays the same size year after year.
     */
    @Synchronized
    fun mark(id: String, date: LocalDate, today: LocalDate, done: Boolean, by: String? = null): Boolean {
        val c = chore(id) ?: return false
        if (date.isAfter(today) || date.isBefore(today.minusDays(EDIT_DAYS))) return false
        val doer = by ?: turnFor(c, date, history(id))
        if (done && person(doer) == null) return false
        val days = data.done[id].orEmpty()
        val key = date.toString()
        var next = if (done) days + (key to doer) else days - key
        val cutoff = today.minusDays(KEEP_DAYS).toString()
        val newest = next.keys.maxOrNull()
        next = next.filterKeys { it >= cutoff || it == newest }
        if (next != days) {
            change(data.copy(done = data.done + (id to next)))
            refreshSettledFor(date, today)
        }
        return true
    }

    /**
     * Settles every finished month before [today]'s month that is not yet in [ChoresData.ledger].
     * Safe to call repeatedly: already-settled months are never overwritten here.
     */
    @Synchronized
    fun settle(today: LocalDate) {
        val currentMonth = YearMonth.from(today)
        val first = PiggyBank.earliestActiveMonth(this) ?: return
        if (!first.isBefore(currentMonth)) return
        val existing = data.ledger.map { it.month }.toSet()
        val added = ArrayList<MonthLedger>()
        var m = first
        while (m.isBefore(currentMonth)) {
            val key = m.toString()
            if (key !in existing) added += PiggyBank.settleMonth(this, m, today)
            m = m.plusMonths(1)
        }
        if (added.isNotEmpty()) {
            val merged = (data.ledger + added).sortedBy { it.month }
            change(data.copy(ledger = merged))
        }
    }

    /** Settles any past months and returns the current month's piggy bank and global accumulated ranking. */
    @Synchronized
    fun piggyBank(today: LocalDate): BankSummary {
        settle(today)
        val ym = YearMonth.from(today)
        val current = PiggyBank.evaluateMonth(this, ym, today)
        val dayValue = Math.round(PiggyBank.MONTHLY_CAP_CENTS.toDouble() / ym.lengthOfMonth()).toInt()
        return BankSummary(
            month = ym,
            capCents = PiggyBank.MONTHLY_CAP_CENTS,
            dayValueCents = dayValue,
            current = current,
            ranking = PiggyBank.ranking(data.people, data.ledger),
            ledger = data.ledger,
        )
    }

    /** If a grace-day or cross-month late check-in lands on a recently settled month, refresh that month's ledger entry. */
    private fun refreshSettledFor(date: LocalDate, today: LocalDate) {
        if (data.ledger.isEmpty()) return
        val targets = buildSet {
            val dateMonth = YearMonth.from(date)
            val todayMonth = YearMonth.from(today)
            if (dateMonth.isBefore(todayMonth)) add(dateMonth)
            if (today.dayOfMonth <= 7) add(todayMonth.minusMonths(1))
        }
        if (targets.isEmpty()) return
        var changed = false
        val updated = data.ledger.map { entry ->
            val ym = runCatching { YearMonth.parse(entry.month) }.getOrNull()
            if (ym != null && ym in targets) {
                val fresh = PiggyBank.settleMonth(this, ym, today)
                if (fresh != entry) changed = true
                fresh
            } else {
                entry
            }
        }
        if (changed) change(data.copy(ledger = updated))
    }

    // ---- editing ----

    /**
     * Adds a chore (blank [Chore.id]) or replaces the one with that id, after cleaning it up. A new
     * schedule, or new people taking turns, starts [today], so a change never leaves the chore late for
     * a date it did not have. Returns the chore saved, or null when it was refused.
     */
    @Synchronized
    fun save(input: Chore, today: LocalDate): Chore? {
        val clean = clean(input, today) ?: return null
        val old = data.chores.firstOrNull { it.id == input.id }
        if (input.id.isNotBlank() && old == null) return null
        if (old == null) {
            if (data.chores.size >= MAX_CHORES) return null
            val id = "c${(data.chores.mapNotNull { it.id.drop(1).toIntOrNull() }.maxOrNull() ?: 0) + 1}"
            val added = clean.copy(id = id, since = today.toString())
            change(data.copy(chores = data.chores + added))
            return added
        }
        val sameSchedule = old.cadence == clean.cadence && old.every == clean.every && old.days == clean.days && old.start == clean.start && old.who == clean.who
        val saved = clean.copy(id = old.id, since = if (sameSchedule) old.since else today.toString())
        if (saved != old) change(data.copy(chores = data.chores.map { if (it.id == old.id) saved else it }))
        return saved
    }

    @Synchronized
    fun remove(id: String): Boolean {
        if (chore(id) == null) return false
        change(data.copy(chores = data.chores.filter { it.id != id }, done = data.done - id))
        return true
    }

    private fun clean(c: Chore, today: LocalDate): Chore? {
        val title = c.title.trim().replace(Regex("\\s+"), " ").take(TITLE_MAX)
        val who = c.who.distinct()
        if (title.isEmpty() || who.isEmpty() || who.any { person(it) == null }) return null
        val days = c.days.distinct().sorted()
        if (days.any { it !in 1..7 }) return null
        val base = Chore(c.id, who, title, c.cadence)
        return when (c.cadence) {
            Cadence.EVERY -> if (c.every !in 1..MAX_EVERY_DAYS) null else base.copy(every = c.every)
            Cadence.WEEKLY -> if (days.isEmpty()) null else base.copy(days = days)
            Cadence.MONTHLY -> {
                if (days.size != 1 || c.every !in 1..MAX_EVERY_MONTHS) return null
                val start = c.start?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.from(today)
                base.copy(every = c.every, days = days, start = start.toString())
            }
            Cadence.NEEDED -> base
        }
    }

    // ---- what is owed ----

    /** What [who] (everyone when null) still owes today: the latest first, then in the list's order. */
    @Synchronized
    fun pending(today: LocalDate, who: String? = null): List<Due> =
        data.chores.mapNotNull { due(it, today) }.filter { who == null || it.person == who }.sortedBy { it.since }

    /** The chore owed today, and by whom, or null. */
    @Synchronized
    fun due(c: Chore, today: LocalDate): Due? {
        val h = history(c.id)
        return when (c.cadence) {
            Cadence.NEEDED -> null
            Cadence.EVERY -> {
                if (today in h) return null
                val owed = nextOwed(c, h, today)
                if (owed.isAfter(today)) null else Due(c, owed, turnAfterLast(c, h))
            }
            Cadence.WEEKLY, Cadence.MONTHLY -> {
                val w = windows(c, today, today).firstOrNull { today in it } ?: return null
                if (w.date.isAfter(today) || w.doneIn(h)) null else Due(c, w.date, w.turn)
            }
        }
    }

    /** The next day the chore is up and not done yet (today when it is owed now), and whose turn it is. Null for "when needed". */
    @Synchronized
    fun next(c: Chore, today: LocalDate): Pair<LocalDate, String>? {
        val h = history(c.id)
        return when (c.cadence) {
            Cadence.NEEDED -> null
            Cadence.EVERY -> (if (today in h) today.plusDays(c.every.toLong()) else maxOf(today, nextOwed(c, h, today))) to turnAfterLast(c, h)
            Cadence.WEEKLY, Cadence.MONTHLY ->
                windows(c, today, today.plusDays(lookAhead(c))).firstOrNull { !it.end.isBefore(today) && !it.doneIn(h) }?.let { maxOf(it.date, today) to it.turn }
        }
    }

    /**
     * Whether doing the chore today counts for its next date, which is still ahead: always for "every N
     * days" (the count starts again), and inside the date's window for a dated chore.
     */
    @Synchronized
    fun canDoEarly(c: Chore, today: LocalDate): Boolean {
        val h = history(c.id)
        if (today in h) return false
        return when (c.cadence) {
            Cadence.NEEDED -> false
            Cadence.EVERY -> due(c, today) == null
            Cadence.WEEKLY, Cadence.MONTHLY -> windows(c, today, today).any { today in it && it.date.isAfter(today) && !it.doneIn(h) }
        }
    }

    /**
     * The days inside the [GRACE_DAYS] before [today] on which the chore was up and nobody ticked it:
     * what "I did it yesterday but forgot to mark" can still be filed on. Oldest first.
     */
    @Synchronized
    fun missed(c: Chore, today: LocalDate): List<LocalDate> {
        val from = today.minusDays(GRACE_DAYS)
        val to = today.minusDays(1)
        val h = history(c.id)
        return when (c.cadence) {
            Cadence.NEEDED -> emptyList()
            Cadence.EVERY -> {
                if (c.every == 1) {
                    val start = since(c)?.let { maxOf(from, it) } ?: from
                    generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }
                        .filter { it !in h }.toList()
                } else {
                    val owed = nextOwed(c, h, today)
                    if (!owed.isBefore(from) && !owed.isAfter(to) && owed !in h) listOf(owed) else emptyList()
                }
            }
            Cadence.WEEKLY, Cadence.MONTHLY -> windows(c, from, to)
                .filter { !it.date.isBefore(from) && !it.date.isAfter(to) && !it.doneIn(h) }.map { it.date }
        }
    }

    /** The calendar from [from] to [to]: what was done on each day and by whom, and what is due, late or was missed, and whose turn. */
    @Synchronized
    fun calendar(from: LocalDate, to: LocalDate, today: LocalDate): List<Entry> {
        val out = ArrayList<Entry>()
        for (c in data.chores) {
            val h = history(c.id)
            h.subMap(from, true, to, true).forEach { (d, by) -> out += Entry(d, c, Status.DONE, by) }
            when (c.cadence) {
                Cadence.NEEDED -> Unit
                Cadence.EVERY -> {
                    var d = if (today in h) today.plusDays(c.every.toLong()) else maxOf(today, nextOwed(c, h, today))
                    val late = today !in h && nextOwed(c, h, today).isBefore(today)
                    // Ahead, the turn keeps going round from whoever is next
                    var turn = c.who.indexOf(turnAfterLast(c, h)).coerceAtLeast(0)
                    while (!d.isAfter(to)) {
                        if (!d.isBefore(from)) out += Entry(d, c, if (late && d == today) Status.LATE else Status.TODO, c.who[turn % c.who.size])
                        d = d.plusDays(c.every.toLong())
                        turn++
                    }
                }
                Cadence.WEEKLY, Cadence.MONTHLY -> windows(c, from, to).forEach { w ->
                    if (w.date.isBefore(from) || w.date.isAfter(to) || w.doneIn(h)) return@forEach
                    val status = when {
                        !w.date.isBefore(today) -> Status.TODO
                        !w.end.isBefore(today) -> Status.LATE
                        else -> Status.MISSED
                    }
                    out += Entry(w.date, c, status, w.turn)
                }
            }
        }
        val order = data.chores.withIndex().associate { it.value.id to it.index }
        return out.sortedWith(compareBy<Entry> { it.date }.thenBy { order[it.chore.id] ?: 0 })
    }

    // ---- turns and windows ----

    /** Whose turn the chore was on [date]. */
    @Synchronized fun turnOn(c: Chore, date: LocalDate): String = turnFor(c, date, history(c.id))

    /** "Every N days": the person after whoever did it last, or the first one. */
    private fun turnAfterLast(c: Chore, h: TreeMap<LocalDate, String>): String {
        val last = h.lastEntry()?.value
        val i = c.who.indexOf(last)
        return c.who[if (i < 0) 0 else (i + 1) % c.who.size]
    }

    /** Whose turn a chore is on [date] (the person a check-in without a name is credited to). */
    internal fun turnFor(c: Chore, date: LocalDate, h: TreeMap<LocalDate, String>): String = when (c.cadence) {
        Cadence.WEEKLY, Cadence.MONTHLY -> windows(c, date, date).firstOrNull { date in it }?.turn ?: c.who.first()
        Cadence.EVERY -> turnAfterLast(c, TreeMap(h.headMap(date)))
        Cadence.NEEDED -> c.who.first()
    }

    /** When an "every N days" chore is owed: N days after the last time, or from the day it began. */
    private fun nextOwed(c: Chore, h: TreeMap<LocalDate, String>, today: LocalDate): LocalDate =
        h.lastEntry()?.key?.plusDays(c.every.toLong()) ?: since(c) ?: today

    internal fun since(c: Chore): LocalDate? = c.since?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun lookAhead(c: Chore) = if (c.cadence == Cadence.MONTHLY) 31L * (c.every + 1) else 14L

    /** A dated chore's date, the window it owns, and whose turn it is. */
    internal class Window(val date: LocalDate, val start: LocalDate, val end: LocalDate, val turn: String) {
        operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
        fun doneIn(h: TreeMap<LocalDate, String>) = h.subMap(start, true, end, true).isNotEmpty()
    }

    /** The windows around [from]..[to]. Dates before the chore began are left out. */
    internal fun windows(c: Chore, from: LocalDate, to: LocalDate): List<Window> {
        val margin = lookAhead(c)
        val dates = Schedule.dates(c, from.minusDays(margin), to.plusDays(margin))
        val begin = since(c)
        return dates.indices.mapNotNull { i ->
            val d = dates[i]
            if (begin != null && d.isBefore(begin)) return@mapNotNull null
            val before = if (i > 0) ChronoUnit.DAYS.between(dates[i - 1], d) else if (i + 1 < dates.size) ChronoUnit.DAYS.between(d, dates[i + 1]) else 7
            val after = if (i + 1 < dates.size) ChronoUnit.DAYS.between(d, dates[i + 1]) else before
            var start = d.minusDays(before / 2)
            // The first date the chore has: doing it earlier than the day it began does not count
            if (begin != null && start.isBefore(begin)) start = begin
            val turn = c.who[Math.floorMod(Schedule.index(c, d), c.who.size.toLong()).toInt()]
            Window(d, start, d.plusDays(after - after / 2 - 1), turn)
        }
    }

    private fun change(next: ChoresData) { data = next; parsed.clear(); onChange(next) }

    companion object {
        const val GRACE_DAYS = 2L
        /** How far back a check-in can be fixed by hand. */
        const val EDIT_DAYS = 60L
        /** Two years of check-ins are kept; older ones go, except each chore's last time. */
        const val KEEP_DAYS = 730L
        const val TITLE_MAX = 60
        const val NAME_MAX = 20
        const val MAX_PEOPLE = 8
        const val MAX_CHORES = 120
        const val MAX_EVERY_DAYS = 90
        const val MAX_EVERY_MONTHS = 12
        /** People's colours, in the order they are handed out: soft enough for the dark screens. */
        val PALETTE = listOf("#8FB3E0", "#E3A3BB", "#9CCB9A", "#E6C07B", "#B7A3E0", "#E39F86", "#7FCFC9", "#CFCF8A")
    }
}

/** The dates of weekly and monthly chores, and how a schedule is said in Portuguese. */
object Schedule {
    private val WEEKDAYS = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")

    fun weekday(n: Int): String = WEEKDAYS[(n - 1).coerceIn(0, 6)]

    /** The dates of a weekly or monthly chore from [from] to [to], oldest first. */
    fun dates(c: Chore, from: LocalDate, to: LocalDate): List<LocalDate> = when (c.cadence) {
        Cadence.WEEKLY -> generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.filter { it.dayOfWeek.value in c.days }.toList()
        Cadence.MONTHLY -> {
            val start = startMonth(c) ?: YearMonth.from(from)
            val weekday = DayOfWeek.of(c.days.firstOrNull()?.coerceIn(1, 7) ?: 6)
            val step = c.every.coerceAtLeast(1).toLong()
            var m = start
            val first = YearMonth.from(from)
            if (m.isBefore(first)) m = m.plusMonths(((ChronoUnit.MONTHS.between(m, first) + step - 1) / step) * step)
            val out = ArrayList<LocalDate>()
            while (!m.atDay(1).isAfter(to)) {
                val d = m.atDay(1).with(TemporalAdjusters.firstInMonth(weekday))
                if (!d.isBefore(from) && !d.isAfter(to)) out += d
                m = m.plusMonths(step)
            }
            out
        }
        else -> emptyList()
    }

    /**
     * Which date of the chore [date] is, counted on a fixed calendar: the turn goes round with it. Weekly
     * dates count from a fixed Monday, so the first weekday of the list is always the first person's
     * (Tuesday's sweeping stays Jean's), and editing a chore never swaps whose day it is. Monthly ones
     * count from their [Chore.start]. Arithmetic only: it costs the same after ten years as after a week.
     */
    fun index(c: Chore, date: LocalDate): Long = when (c.cadence) {
        Cadence.WEEKLY -> {
            val weeks = Math.floorDiv(ChronoUnit.DAYS.between(EPOCH, date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))), 7L)
            weeks * c.days.size + c.days.count { it < date.dayOfWeek.value }
        }
        Cadence.MONTHLY -> {
            val start = startMonth(c) ?: YearMonth.from(date)
            Math.floorDiv(ChronoUnit.MONTHS.between(start, YearMonth.from(date)), c.every.coerceAtLeast(1).toLong())
        }
        else -> 0
    }

    private fun startMonth(c: Chore) = c.start?.let { runCatching { YearMonth.parse(it) }.getOrNull() }

    /** A Monday. */
    private val EPOCH = LocalDate.of(2024, 1, 1)

    /** "Todo dia", "A cada 3 dias", "Toda terça", "Terça e sexta", "1º sábado do mês, a cada 2 meses", "Quando precisar". */
    fun describe(c: Chore): String = when (c.cadence) {
        Cadence.EVERY -> if (c.every == 1) "Todo dia" else "A cada ${c.every} dias"
        Cadence.WEEKLY -> when {
            c.days.size == 7 -> "Todo dia"
            c.days.size == 1 -> (if (c.days[0] >= 6) "Todo " else "Toda ") + weekday(c.days[0])
            else -> c.days.map(::weekday).let { it.dropLast(1).joinToString(", ") + " e " + it.last() }.replaceFirstChar { it.uppercase() }
        }
        Cadence.MONTHLY -> "${if ((c.days.firstOrNull() ?: 6) >= 6) "1º" else "1ª"} ${weekday(c.days.firstOrNull() ?: 6)} do mês" +
            if (c.every > 1) ", a cada ${c.every} meses" else ""
        Cadence.NEEDED -> "Quando precisar"
    }
}

/** The house's chores as they were first split, for the first time the TV opens the board. */
object ChorePlan {
    fun default(today: LocalDate): ChoresData {
        val since = today.toString()
        // The windows go on the first Saturday: the first month is the first one whose Saturday is still ahead
        val thisMonth = YearMonth.from(today)
        val first = if (thisMonth.atDay(1).with(TemporalAdjusters.firstInMonth(DayOfWeek.SATURDAY)).isBefore(today)) thisMonth.plusMonths(1) else thisMonth
        var n = 0
        fun c(who: List<String>, title: String, cadence: Cadence, every: Int = 1, days: List<Int> = emptyList(), start: YearMonth? = null) =
            Chore("c${++n}", who, title, cadence, every, days, start?.toString(), since)
        val j = listOf(JEAN)
        val e = listOf(EMMILY)
        val chores = listOf(
            c(j, "Limpar o cocô e o xixi do Afonso", Cadence.EVERY),
            c(j, "Trocar o lixo", Cadence.EVERY, every = 2),
            c(j, "Regar as plantas", Cadence.EVERY, every = 3),
            c(j, "Limpar o banheiro e o terraço", Cadence.WEEKLY, days = listOf(6)),
            c(j, "Lavar a caminha do Afonso", Cadence.WEEKLY, days = listOf(3)),
            c(j, "Lavar a garagem", Cadence.NEEDED),
            c(j, "Tirar o mato do jardim", Cadence.NEEDED),
            c(j, "Lavar as lixeiras", Cadence.NEEDED),
            c(e, "Lavar os potinhos do Afonso", Cadence.EVERY),
            c(e, "Lavar, estender e dobrar a roupa", Cadence.EVERY, every = 3),
            c(e, "Trocar o lençol e as toalhas de banho e de rosto", Cadence.WEEKLY, days = listOf(7)),
            c(e, "Limpar o sofá e lavar as mantas e capas", Cadence.WEEKLY, days = listOf(6)),
            c(e, "Limpar a geladeira por dentro", Cadence.NEEDED),
            c(e, "Lavar os tênis", Cadence.NEEDED),
            c(e, "Lavar os tapetes", Cadence.NEEDED),
            // The floor twice a week: on Tuesday Jean sweeps and Emmily mops, on Friday the other way round
            c(j + e, "Varrer ou aspirar os dois andares", Cadence.WEEKLY, days = listOf(2, 5)),
            c(e + j, "Passar pano nos dois andares", Cadence.WEEKLY, days = listOf(2, 5)),
            // The windows once a month: the first month Jean upstairs and the terrace, Emmily downstairs; then they swap
            c(j + e, "Limpar as janelas de cima e do terraço", Cadence.MONTHLY, days = listOf(6), start = first),
            c(e + j, "Limpar as janelas de baixo", Cadence.MONTHLY, days = listOf(6), start = first),
        )
        val people = listOf(Housemate(JEAN, "Jean", Chores.PALETTE[0]), Housemate(EMMILY, "Emmily", Chores.PALETTE[1]))
        return ChoresData(people = people, chores = chores)
    }

    const val JEAN = "jean"
    const val EMMILY = "emmily"
}

/** The board's file: written whole through a temporary file, so a power cut never leaves half of it. */
class ChoresStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * The saved board, or null the first time (no file yet). A file that cannot be read is set aside
     * as chores.json.bad instead of being written over, so nothing is lost by a bug or a bad edit.
     */
    fun load(): ChoresData? {
        if (!file.exists()) return null
        return runCatching {
            val raw = json.parseToJsonElement(file.readText()) as JsonObject
            json.decodeFromJsonElement(ChoresData.serializer(), migrate(raw))
        }.getOrElse {
            file.renameTo(File(file.parentFile, "${file.name}.bad"))
            null
        }
    }

    /** Brings an older file up to [ChoresData.VERSION], one step per version. A file from a newer app is refused. */
    private fun migrate(raw: JsonObject): JsonObject {
        val version = (raw["version"] as? JsonPrimitive)?.intOrNull ?: 1
        require(version <= ChoresData.VERSION) { "chores file from a newer version ($version)" }
        // No older format yet: version 2 would go here as `if (version < 2) raw = toV2(raw)`
        return raw
    }

    @Synchronized
    fun save(data: ChoresData) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(data))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }
}
