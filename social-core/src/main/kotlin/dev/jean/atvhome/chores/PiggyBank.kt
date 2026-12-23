package dev.jean.atvhome.chores

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * The settled result of one finished month: what each person built in their piggy bank and what
 * they won in real money (both in centavos). Kept in [ChoresData.ledger] so later chore edits or
 * history pruning never rewrite past winnings.
 */
@Serializable
data class MonthLedger(
    /** "yyyy-MM" */
    val month: String,
    /** person id -> centavos earned in the piggy bank that month (0..[PiggyBank.MONTHLY_CAP_CENTS]). */
    val earned: Map<String, Int>,
    /** person id -> centavos won in real money that month (winner gets earned, tie splits top earned, others 0). */
    val payout: Map<String, Int>,
)

/** One person's piggy bank for the current month. */
data class PersonBank(
    val person: Housemate,
    val cents: Int,
    val daysDone: Int,
    val daysTotal: Int,
)

/** One person's accumulated real-money winnings across all finished months. */
data class RankingEntry(
    val person: Housemate,
    val totalCents: Int,
    val wins: Int,
)

/** Everything the TV and phones need to show the monthly piggy bank and global ranking. */
data class BankSummary(
    val month: YearMonth,
    val capCents: Int,
    val dayValueCents: Int,
    val current: List<PersonBank>,
    val ranking: List<RankingEntry>,
    val ledger: List<MonthLedger>,
)

/**
 * Monthly piggy bank and global ranking rules:
 * - Completing every scheduled chore on time every day of a month always totals R$ 100,00 ([MONTHLY_CAP_CENTS]).
 * - Every calendar day of the month has equal value (`100 / daysInMonth`), split equally among that
 *   person's chores on that day, so adding or removing chores never changes the final monthly cap.
 * - Late chores pay less the later they are done ([lateFactor]).
 * - At the end of each month, whoever built the highest value wins that real money; a tie splits
 *   the top value equally among the tied leaders; everyone else gets R$ 0,00.
 */
object PiggyBank {
    const val MONTHLY_CAP_CENTS = 10_000

    /** Multiplier for a chore done [lateDays] days after its scheduled date (0 or negative = on time/early). */
    fun lateFactor(lateDays: Int): Double = when {
        lateDays <= 0 -> 1.0
        lateDays == 1 -> 0.75
        lateDays == 2 -> 0.50
        lateDays == 3 -> 0.25
        lateDays == 4 -> 0.15
        else -> 0.10
    }

    /** Who wins real money at the end of a month: top scorer wins their earned value; a tie splits the R$ 100 pool (R$ 50 each for 2). */
    fun payouts(earned: Map<String, Int>): Map<String, Int> {
        val top = earned.values.maxOrNull() ?: 0
        if (top <= 0) return earned.keys.associateWith { 0 }
        val winners = earned.filterValues { it == top }.keys
        val share = if (winners.size == 1) top else MONTHLY_CAP_CENTS / winners.size
        return earned.keys.associateWith { if (it in winners) share else 0 }
    }

    /** Evaluates each person's piggy bank for [ym] as of [today]. */
    fun evaluateMonth(board: Chores, ym: YearMonth, today: LocalDate): List<PersonBank> {
        val snap = board.snapshot()
        val monthStart = ym.atDay(1)
        val monthEnd = ym.atEndOfMonth()
        val daysInMonth = ym.lengthOfMonth()
        if (today.isBefore(monthStart)) {
            return snap.people.map { PersonBank(it, 0, 0, daysInMonth) }
        }
        val asOf = minOf(today, monthEnd)
        val slots = HashMap<String, HashMap<LocalDate, MutableList<Double>>>()
        fun addSlot(personId: String, date: LocalDate, mult: Double) {
            slots.getOrPut(personId) { HashMap() }.getOrPut(date) { ArrayList() }.add(mult)
        }

        for (c in snap.chores) {
            when (c.cadence) {
                Cadence.NEEDED -> Unit
                Cadence.WEEKLY, Cadence.MONTHLY -> {
                    val h = board.history(c.id)
                    board.windows(c, monthStart, monthEnd).forEach { w ->
                        if (w.date.isBefore(monthStart) || w.date.isAfter(asOf)) return@forEach
                        val windowEnd = minOf(w.end, today)
                        val mult = if (windowEnd.isBefore(w.start)) {
                            0.0
                        } else {
                            val sub = h.subMap(w.start, true, windowEnd, true)
                            if (sub.isEmpty()) 0.0 else lateFactor(ChronoUnit.DAYS.between(w.date, sub.firstKey()).toInt())
                        }
                        addSlot(w.turn, w.date, mult)
                    }
                }
                Cadence.EVERY -> {
                    val h = board.history(c.id)
                    val choreSince = board.since(c)
                    if (choreSince != null && choreSince.isAfter(asOf)) continue
                    if (c.every == 1) {
                        var d = maxOf(monthStart, choreSince ?: monthStart)
                        while (!d.isAfter(asOf)) {
                            val turn = if (c.who.size == 1) c.who[0] else board.turnFor(c, d, h)
                            addSlot(turn, d, if (d in h) 1.0 else 0.0)
                            d = d.plusDays(1)
                        }
                    } else {
                        val prev = h.lowerEntry(monthStart)
                        var nextOwed = prev?.key?.plusDays(c.every.toLong()) ?: choreSince ?: monthStart
                        var turnIdx = prev?.value?.let { v ->
                            c.who.indexOf(v).let { if (it < 0) 0 else (it + 1) % c.who.size }
                        } ?: 0
                        for ((doneDate, by) in h.subMap(monthStart, true, today, true)) {
                            if (nextOwed.isAfter(asOf)) {
                                if (doneDate.isAfter(asOf)) break
                                addSlot(c.who[turnIdx], doneDate, 1.0)
                            } else {
                                val lateDays = ChronoUnit.DAYS.between(nextOwed, doneDate).toInt().coerceAtLeast(0)
                                val slotDate = if (nextOwed.isBefore(monthStart)) doneDate else nextOwed
                                if (!slotDate.isAfter(asOf)) addSlot(c.who[turnIdx], slotDate, lateFactor(lateDays))
                            }
                            nextOwed = doneDate.plusDays(c.every.toLong())
                            turnIdx = c.who.indexOf(by).let { if (it < 0) 0 else (it + 1) % c.who.size }
                        }
                        if (!nextOwed.isAfter(asOf)) {
                            val slotDate = maxOf(nextOwed, monthStart)
                            if (!slotDate.isAfter(asOf)) addSlot(c.who[turnIdx], slotDate, 0.0)
                        }
                    }
                }
            }
        }

        return snap.people.map { p ->
            val myScheduled = snap.chores.filter { it.cadence != Cadence.NEEDED && p.id in it.who }
            if (myScheduled.isEmpty()) {
                PersonBank(p, 0, 0, daysInMonth)
            } else {
                val sinceDates = myScheduled.map { board.since(it) }
                val trackingStart = if (sinceDates.any { it == null }) {
                    monthStart
                } else {
                    maxOf(monthStart, sinceDates.filterNotNull().min())
                }
                if (trackingStart.isAfter(asOf)) {
                    PersonBank(p, 0, 0, daysInMonth)
                } else {
                    val pSlots = slots[p.id].orEmpty()
                    var scoreSum = 0.0
                    var fullDays = 0
                    var d = trackingStart
                    while (!d.isAfter(asOf)) {
                        val dayMults = pSlots[d]
                        val dayScore = if (dayMults.isNullOrEmpty()) 1.0 else dayMults.sum() / dayMults.size
                        scoreSum += dayScore
                        if (dayScore >= 0.9999) fullDays++
                        d = d.plusDays(1)
                    }
                    val cents = Math.round((scoreSum / daysInMonth) * MONTHLY_CAP_CENTS).toInt().coerceIn(0, MONTHLY_CAP_CENTS)
                    PersonBank(p, cents, fullDays, daysInMonth)
                }
            }
        }
    }

    /** Builds a [MonthLedger] entry for a finished month [ym]. */
    fun settleMonth(board: Chores, ym: YearMonth, today: LocalDate): MonthLedger {
        val evaluated = evaluateMonth(board, ym, today)
        val earned = evaluated.associate { it.person.id to it.cents }
        return MonthLedger(ym.toString(), earned, payouts(earned))
    }

    /** Earliest month with any activity (a chore's [Chore.since] or a check-in date), or null if none. */
    fun earliestActiveMonth(board: Chores): YearMonth? {
        val snap = board.snapshot()
        val dates = ArrayList<LocalDate>()
        snap.chores.forEach { c ->
            board.since(c)?.let(dates::add)
            board.history(c.id).firstEntry()?.key?.let(dates::add)
        }
        return dates.minOrNull()?.let { YearMonth.from(it) }
    }

    /** Builds the global accumulated ranking from [ledger] for all current housemates. */
    fun ranking(people: List<Housemate>, ledger: List<MonthLedger>): List<RankingEntry> {
        val totals = HashMap<String, Int>()
        val wins = HashMap<String, Int>()
        ledger.forEach { m ->
            m.payout.forEach { (id, cents) ->
                if (cents > 0) {
                    totals[id] = (totals[id] ?: 0) + cents
                    wins[id] = (wins[id] ?: 0) + 1
                }
            }
        }
        return people.withIndex()
            .map { (idx, p) -> idx to RankingEntry(p, totals[p.id] ?: 0, wins[p.id] ?: 0) }
            .sortedWith(compareByDescending<Pair<Int, RankingEntry>> { it.second.totalCents }.thenBy { it.first })
            .map { it.second }
    }

    /** Formats centavos as Brazilian reais, e.g. 8800 -> "R$ 88,00", 323 -> "R$ 3,23". */
    fun formatReais(cents: Int): String {
        val abs = kotlin.math.abs(cents)
        val prefix = if (cents < 0) "-R$ " else "R$ "
        return "%s%d,%02d".format(prefix, abs / 100, abs % 100)
    }
}
