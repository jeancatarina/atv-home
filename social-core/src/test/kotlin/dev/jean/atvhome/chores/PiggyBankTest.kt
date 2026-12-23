package dev.jean.atvhome.chores

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

class PiggyBankTest {
    private val people = listOf(
        Housemate("jean", "Jean", "#8FB3E0"),
        Housemate("emmily", "Emmily", "#E3A3BB"),
    )

    private fun board(vararg chores: Chore) = Chores(ChoresData(people = people, chores = chores.toList()))
    private fun chore(
        id: String,
        cadence: Cadence,
        every: Int = 1,
        days: List<Int> = emptyList(),
        since: LocalDate,
        who: List<String> = listOf("jean"),
    ) = Chore(id, who, "Tarefa $id", cadence, every, days, null, since.toString())

    @Test fun completingEveryDayOnTimeAlwaysTotals100ReaisRegardlessOfMonthLength() {
        val months = listOf(
            YearMonth.of(2027, 2), // 28 days
            YearMonth.of(2028, 2), // 29 days (leap)
            YearMonth.of(2027, 4), // 30 days
            YearMonth.of(2027, 1), // 31 days
        )
        for (ym in months) {
            val start = ym.atDay(1)
            val end = ym.atEndOfMonth()
            val b = board(
                chore("j1", Cadence.EVERY, since = start, who = listOf("jean")),
                chore("e1", Cadence.WEEKLY, days = listOf(3, 6), since = start, who = listOf("emmily")),
            )
            var d = start
            while (!d.isAfter(end)) {
                b.mark("j1", d, d, true, by = "jean")
                if (d.dayOfWeek.value in listOf(3, 6)) b.mark("e1", d, d, true, by = "emmily")
                d = d.plusDays(1)
            }
            val summary = b.piggyBank(end)
            assertEquals("Jean in $ym", 10_000, summary.current.single { it.person.id == "jean" }.cents)
            assertEquals("Emmily in $ym", 10_000, summary.current.single { it.person.id == "emmily" }.cents)
        }
    }

    @Test fun eachCompletedDayIncreasesThePiggyBankAndAddingOrRemovingChoresDoesNotChangeTheCap() {
        val ym = YearMonth.of(2027, 1) // 31 days
        val start = ym.atDay(1)
        val b = board(chore("j1", Cadence.EVERY, since = start, who = listOf("jean")))

        // Day 1 not done yet -> 0
        assertEquals(0, b.piggyBank(start).current.single { it.person.id == "jean" }.cents)
        // Day 1 done -> 1/31 of R$ 100,00 = R$ 3,23 (323 cents)
        b.mark("j1", start, start, true, by = "jean")
        val day1Cents = b.piggyBank(start).current.single { it.person.id == "jean" }.cents
        assertEquals(323, day1Cents)

        // Add a second daily chore on day 10 and remove it on day 20: total at end of month is still exact R$ 100,00
        var extraId: String? = null
        var d = start.plusDays(1)
        while (!d.isAfter(ym.atEndOfMonth())) {
            if (d.dayOfMonth == 10) {
                extraId = b.save(Chore("", listOf("jean"), "Extra", Cadence.EVERY), d)!!.id
            }
            if (d.dayOfMonth == 20 && extraId != null) {
                b.remove(extraId)
                extraId = null
            }
            b.mark("j1", d, d, true, by = "jean")
            if (extraId != null) b.mark(extraId, d, d, true, by = "jean")
            d = d.plusDays(1)
        }
        assertEquals(10_000, b.piggyBank(ym.atEndOfMonth()).current.single { it.person.id == "jean" }.cents)
    }

    @Test fun lateChoresPayLessAndLaterPaysEvenLess() {
        val ym = YearMonth.of(2027, 1)
        val start = ym.atDay(1)
        val sat = LocalDate.of(2027, 1, 2) // First Saturday of Jan 2027

        fun scoreWhenDoneOn(doneDate: LocalDate?): Int {
            val b = board(chore("banheiro", Cadence.WEEKLY, days = listOf(6), since = start, who = listOf("jean")))
            if (doneDate != null) b.mark("banheiro", doneDate, doneDate, true, by = "jean")
            return b.piggyBank(sat.plusDays(3)).current.single { it.person.id == "jean" }.cents
        }

        val onTime = scoreWhenDoneOn(sat)
        val late1 = scoreWhenDoneOn(sat.plusDays(1))
        val late2 = scoreWhenDoneOn(sat.plusDays(2))
        val late3 = scoreWhenDoneOn(sat.plusDays(3))
        val missed = scoreWhenDoneOn(null)

        assertTrue("onTime ($onTime) > late1 ($late1)", onTime > late1)
        assertTrue("late1 ($late1) > late2 ($late2)", late1 > late2)
        assertTrue("late2 ($late2) > late3 ($late3)", late2 > late3)
        assertTrue("late3 ($late3) > missed ($missed)", late3 > missed)
    }

    @Test fun payoutsAwardWinnerTheirValueAndSplitTiesEqually() {
        // User's example: 88 vs 87 -> winner gets 88, other gets 0
        assertEquals(
            mapOf("jean" to 8800, "emmily" to 0),
            PiggyBank.payouts(mapOf("jean" to 8800, "emmily" to 8700)),
        )
        // Tie at 100 -> 50 each
        assertEquals(
            mapOf("jean" to 5000, "emmily" to 5000),
            PiggyBank.payouts(mapOf("jean" to 10_000, "emmily" to 10_000)),
        )
        // Tie at 88 -> R$ 50 each (pool split)
        assertEquals(
            mapOf("jean" to 5000, "emmily" to 5000),
            PiggyBank.payouts(mapOf("jean" to 8800, "emmily" to 8800)),
        )
        // Everyone at 0 -> 0 each
        assertEquals(
            mapOf("jean" to 0, "emmily" to 0),
            PiggyBank.payouts(mapOf("jean" to 0, "emmily" to 0)),
        )
    }

    @Test fun settlingAMonthUpdatesGlobalRankingAndSurvivesChoreRemovalsAndRestart() {
        val f = File.createTempFile("chores-bank", ".json").apply { delete() }
        val store = ChoresStore(f)
        val jan = YearMonth.of(2027, 1)
        val start = jan.atDay(1)
        val b = Chores(
            ChoresData(
                people = people,
                chores = listOf(
                    chore("j1", Cadence.EVERY, since = start, who = listOf("jean")),
                    chore("e1", Cadence.EVERY, since = start, who = listOf("emmily")),
                ),
            ),
            store::save,
        )
        // Jean completes all 31 days; Emmily misses 1 day
        var d = start
        while (!d.isAfter(jan.atEndOfMonth())) {
            b.mark("j1", d, d, true, by = "jean")
            if (d.dayOfMonth != 15) b.mark("e1", d, d, true, by = "emmily")
            d = d.plusDays(1)
        }

        // February 1st: January settles automatically
        val feb1 = LocalDate.of(2027, 2, 1)
        val summary = b.piggyBank(feb1)
        assertEquals(1, summary.ledger.size)
        assertEquals("2027-01", summary.ledger.single().month)
        assertEquals(10_000, summary.ranking[0].totalCents)
        assertEquals("jean", summary.ranking[0].person.id)
        assertEquals(1, summary.ranking[0].wins)
        assertEquals(0, summary.ranking[1].totalCents)
        assertEquals("emmily", summary.ranking[1].person.id)

        // Removing chores in February does not alter January's settled winnings
        b.remove("j1")
        val reloaded = Chores(store.load()!!)
        val afterReload = reloaded.piggyBank(feb1)
        assertEquals(10_000, afterReload.ranking.single { it.person.id == "jean" }.totalCents)
        assertEquals(0, afterReload.ranking.single { it.person.id == "emmily" }.totalCents)
        f.delete()
    }

    @Test fun formatReaisFormatsBrazilianCurrency() {
        assertEquals("R$ 0,00", PiggyBank.formatReais(0))
        assertEquals("R$ 3,23", PiggyBank.formatReais(323))
        assertEquals("R$ 88,00", PiggyBank.formatReais(8800))
        assertEquals("R$ 100,00", PiggyBank.formatReais(10_000))
    }
}
