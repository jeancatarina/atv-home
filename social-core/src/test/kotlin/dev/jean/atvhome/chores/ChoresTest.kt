package dev.jean.atvhome.chores

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.LocalDate

class ChoresTest {
    // A Sunday, like the day the board was first set up
    private val sunday = LocalDate.of(2026, 12, 6)
    private val people = listOf(Housemate("jean", "Jean", "#8FB3E0"), Housemate("emmily", "Emmily", "#E3A3BB"))

    private fun board(vararg chores: Chore) = Chores(ChoresData(people = people, chores = chores.toList()))
    private fun chore(
        id: String, cadence: Cadence, every: Int = 1, days: List<Int> = emptyList(), start: String? = null,
        since: LocalDate = sunday, who: List<String> = listOf("jean"),
    ) = Chore(id, who, "Tarefa $id", cadence, every, days, start, since.toString())

    @Test fun anEveryDayChoreIsOwedUntilItIsDoneToday() {
        val b = board(chore("a", Cadence.EVERY))
        assertEquals(listOf("a"), b.pending(sunday).map { it.chore.id })
        assertTrue(b.mark("a", sunday, sunday, true))
        assertTrue(b.pending(sunday).isEmpty())
        val monday = sunday.plusDays(1)
        assertEquals(0, b.pending(monday).single().lateDays(monday))
        // Two days without it: late by one
        assertEquals(1, b.pending(monday.plusDays(1)).single().lateDays(monday.plusDays(1)))
    }

    @Test fun aForgottenDayCanBeFiledWithinTheGraceDays() {
        val b = board(chore("a", Cadence.EVERY))
        b.mark("a", sunday, sunday, true)
        val wed = sunday.plusDays(3)
        assertEquals(listOf(sunday.plusDays(1), sunday.plusDays(2)), b.missed(b.chore("a")!!, wed))
        assertTrue(b.mark("a", sunday.plusDays(2), wed, true, "jean"))
        assertEquals(listOf(sunday.plusDays(1)), b.missed(b.chore("a")!!, wed))
        // Older mistakes can still be fixed by hand, up to EDIT_DAYS back
        assertTrue(b.mark("a", sunday.plusDays(1), wed, true, "jean"))
        assertTrue(b.mark("a", sunday.plusDays(1), wed, false))
        assertFalse(b.mark("a", wed.minusDays(Chores.EDIT_DAYS + 1), wed, true, "jean"))
    }

    @Test fun anEveryNDaysChoreComesBackNDaysAfterTheLastTime() {
        val b = board(chore("lixo", Cadence.EVERY, every = 3))
        b.mark("lixo", sunday, sunday, true)
        assertNull(b.due(b.chore("lixo")!!, sunday.plusDays(2)))
        assertNotNull(b.due(b.chore("lixo")!!, sunday.plusDays(3)))
        assertEquals(sunday.plusDays(3), b.next(b.chore("lixo")!!, sunday.plusDays(1))!!.first)
        // On the calendar it shows on the days ahead, every three days
        val cal = b.calendar(sunday, sunday.plusDays(9), sunday).filter { it.status == Status.TODO }.map { it.date }
        assertEquals(listOf(sunday.plusDays(3), sunday.plusDays(6), sunday.plusDays(9)), cal)
    }

    @Test fun aWeeklyChoreIsOwedFromItsDayAndCanBeDoneEarlyOrLate() {
        // Saturday's bathroom, set up on a Sunday: last Saturday is not owed
        val b = board(chore("banheiro", Cadence.WEEKLY, days = listOf(6)))
        val c = b.chore("banheiro")!!
        assertTrue(b.pending(sunday).isEmpty())
        val saturday = sunday.plusDays(6)
        assertNull(b.due(c, saturday.minusDays(1)))
        assertEquals(saturday, b.due(c, saturday)!!.since)
        // Late on Monday still counts for Saturday; by Wednesday the date is missed and next Saturday is ahead
        assertEquals(2, b.due(c, saturday.plusDays(2))!!.lateDays(saturday.plusDays(2)))
        assertNull(b.due(c, saturday.plusDays(4)))
        assertEquals(Status.MISSED, b.calendar(saturday, saturday, saturday.plusDays(4)).single().status)
        // Done early on Thursday: Saturday is not owed, and the calendar shows Thursday done
        assertTrue(b.canDoEarly(c, saturday.minusDays(2)))
        b.mark("banheiro", saturday.minusDays(2), saturday.minusDays(2), true)
        assertNull(b.due(c, saturday))
        val week = b.calendar(sunday.plusDays(1), saturday.plusDays(1), saturday)
        assertEquals(listOf(saturday.minusDays(2) to Status.DONE), week.map { it.date to it.status })
        assertEquals(saturday.plusDays(7), b.next(c, saturday)!!.first)
    }

    @Test fun twoDaysAWeekSplitTheWeekBetweenThem() {
        val b = board(chore("chao", Cadence.WEEKLY, days = listOf(2, 5)))
        val c = b.chore("chao")!!
        val tuesday = sunday.plusDays(2)
        b.mark("chao", tuesday, tuesday, true)
        // Tuesday's floor does not count for Friday's
        val friday = tuesday.plusDays(3)
        assertNotNull(b.due(c, friday))
        assertEquals(listOf(tuesday to Status.DONE, friday to Status.TODO), b.calendar(sunday, friday.plusDays(1), sunday.plusDays(3)).map { it.date to it.status })
    }

    @Test fun aMonthlyChoreFallsOnTheFirstWeekdayAndSkipsMonthsInStep() {
        val c = chore("janelas", Cadence.MONTHLY, every = 2, days = listOf(6), start = "2027-01")
        val dates = Schedule.dates(c, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 6, 30))
        assertEquals(listOf(LocalDate.of(2027, 1, 2), LocalDate.of(2027, 3, 6), LocalDate.of(2027, 5, 1)), dates)
        assertTrue(dates.all { it.dayOfWeek == DayOfWeek.SATURDAY })
        val b = board(c)
        assertNull(b.due(c, LocalDate.of(2027, 1, 1)))
        assertNotNull(b.due(c, LocalDate.of(2027, 1, 2)))
        // Still owed weeks later, inside its long window
        assertNotNull(b.due(c, LocalDate.of(2027, 1, 25)))
    }

    @Test fun sharedChoresGoRoundInTurns() {
        val both = listOf("jean", "emmily")
        val b = board(
            chore("varrer", Cadence.WEEKLY, days = listOf(2, 5), who = both),
            chore("pano", Cadence.WEEKLY, days = listOf(2, 5), who = both.reversed()),
            chore("janelas", Cadence.MONTHLY, days = listOf(6), start = "2027-01", who = both),
            chore("lixo", Cadence.EVERY, every = 2, who = both),
        )
        // Each floor day has one sweeping and the other mopping, swapped on the other day, every week
        val cal = b.calendar(sunday, sunday.plusDays(21), sunday)
        fun turn(id: String, d: LocalDate) = cal.single { it.chore.id == id && it.date == d }.person
        for (w in 0L..2L) {
            val tue = sunday.plusDays(2 + 7 * w)
            val fri = tue.plusDays(3)
            assertEquals("jean", turn("varrer", tue)); assertEquals("emmily", turn("pano", tue))
            assertEquals("emmily", turn("varrer", fri)); assertEquals("jean", turn("pano", fri))
        }
        // The windows swap every month
        val months = b.calendar(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 30), LocalDate.of(2027, 1, 1)).filter { it.chore.id == "janelas" }.map { it.person }
        assertEquals(listOf("jean", "emmily", "jean", "emmily"), months)
        // Pending lists go to whoever's turn it is
        val tuesday = sunday.plusDays(2)
        assertEquals(setOf("varrer"), b.pending(tuesday, "jean").map { it.chore.id }.filter { it != "lixo" }.toSet())
        assertEquals(setOf("pano"), b.pending(tuesday, "emmily").map { it.chore.id }.toSet())
        // "Every N days" goes to the one after whoever did it last, whoever that was
        assertEquals("jean", b.due(b.chore("lixo")!!, sunday)!!.person)
        b.mark("lixo", sunday, sunday, true)
        assertEquals("jean", b.history("lixo")[sunday])
        assertEquals("emmily", b.next(b.chore("lixo")!!, sunday)!!.second)
        b.mark("lixo", sunday.plusDays(2), sunday.plusDays(2), true, by = "emmily")
        assertEquals("jean", b.next(b.chore("lixo")!!, sunday.plusDays(2))!!.second)
        // Someone else doing your turn still counts
        b.mark("varrer", tuesday, tuesday, true, by = "emmily")
        assertNull(b.due(b.chore("varrer")!!, tuesday))
    }

    @Test fun editingAChoreNeverSwapsWhoseDayItIs() {
        val b = board(chore("varrer", Cadence.WEEKLY, days = listOf(2, 5), who = listOf("jean", "emmily")))
        val wednesday = sunday.plusDays(3)
        b.save(b.chore("varrer")!!.copy(title = "Varrer", days = listOf(2, 5, 7)), wednesday)
        b.save(b.chore("varrer")!!.copy(days = listOf(2, 5)), wednesday)
        val tue = sunday.plusDays(9)
        assertEquals("jean", b.calendar(tue, tue, wednesday).single().person)
    }

    @Test fun theDefaultPlanSplitsTheWindowsAndTheFloorBetweenTheTwo() {
        val plan = ChorePlan.default(sunday)
        assertEquals(listOf("Jean", "Emmily"), plan.people.map { it.name })
        assertEquals(2, plan.people.map { it.color }.toSet().size)
        val b = Chores(plan)
        // The first month (January, December's Saturday is gone): Jean upstairs and the terrace, Emmily downstairs; February swaps
        val jan = LocalDate.of(2027, 1, 2)
        val cal = b.calendar(jan, LocalDate.of(2027, 2, 6), sunday).filter { it.chore.title.contains("janelas") }
        assertEquals("jean", cal.single { it.date == jan && it.chore.title.contains("cima") }.person)
        assertEquals("emmily", cal.single { it.date == jan && it.chore.title.contains("baixo") }.person)
        assertEquals("emmily", cal.single { it.date != jan && it.chore.title.contains("cima") }.person)
        assertEquals(plan.chores.size, plan.chores.map { it.id }.toSet().size)
        // The first day nothing is late: only what is every few days, and Sunday's sheets
        val first = b.pending(sunday)
        assertTrue(first.all { it.lateDays(sunday) == 0 })
        assertEquals(listOf(Cadence.WEEKLY), first.map { it.chore.cadence }.filter { it != Cadence.EVERY })
    }

    @Test fun choresAreAddedEditedAndRemovedAndANewScheduleStartsToday() {
        val b = board()
        val added = b.save(Chore("", listOf("emmily"), "  Lavar   o carro ", Cadence.WEEKLY, days = listOf(6, 6, 3)), sunday)!!
        assertEquals("Lavar o carro", added.title)
        assertEquals(listOf(3, 6), added.days)
        assertEquals(sunday.toString(), added.since)
        val later = sunday.plusDays(10)
        b.mark(added.id, later, later, true)
        // Renaming keeps the schedule and its history; changing the days starts it again from that day
        assertEquals(sunday.toString(), b.save(added.copy(title = "Lavar o carro e a moto"), later)!!.since)
        val moved = b.save(added.copy(cadence = Cadence.EVERY, every = 4), later)!!
        assertEquals(later.toString(), moved.since)
        assertEquals(emptyList<Int>(), moved.days)
        assertEquals(1, b.daysOf(added.id).size)
        // Refused: no title, nobody or an unknown person, a bad weekday or interval, an id that does not exist
        assertNull(b.save(Chore("", listOf("jean"), " ", Cadence.NEEDED), sunday))
        assertNull(b.save(Chore("", emptyList(), "x", Cadence.NEEDED), sunday))
        assertNull(b.save(Chore("", listOf("ana"), "x", Cadence.NEEDED), sunday))
        assertNull(b.save(Chore("", listOf("jean"), "x", Cadence.WEEKLY, days = listOf(8)), sunday))
        assertNull(b.save(Chore("", listOf("jean"), "x", Cadence.WEEKLY), sunday))
        assertNull(b.save(Chore("", listOf("jean"), "x", Cadence.EVERY, every = 0), sunday))
        assertNull(b.save(Chore("nope", listOf("jean"), "x", Cadence.NEEDED), sunday))
        assertTrue(b.remove(added.id))
        assertTrue(b.snapshot().done.isEmpty())
        assertFalse(b.remove(added.id))
    }

    @Test fun peopleComeGoAndAreRenamedWithoutLeavingAChoreToNobody() {
        val b = board(chore("a", Cadence.NEEDED, who = listOf("jean")), chore("b", Cadence.WEEKLY, days = listOf(6), who = listOf("jean", "emmily")))
        val ana = b.addPerson(" Ana ")!!
        assertEquals("Ana", ana.name)
        // A colour nobody has yet
        assertTrue(ana.color !in people.map { it.color })
        assertNull(b.addPerson("ana"))
        assertTrue(b.renamePerson(ana.id, "Ana Clara"))
        assertFalse(b.renamePerson(ana.id, "Jean"))
        b.save(b.chore("b")!!.copy(who = listOf("jean", "emmily", ana.id)), sunday)
        // Emmily leaves: out of the turns. Jean cannot leave while a chore is his alone
        assertTrue(b.removePerson("emmily"))
        assertEquals(listOf("jean", ana.id), b.chore("b")!!.who)
        assertFalse(b.removePerson("jean"))
        repeat(Chores.MAX_PEOPLE) { b.addPerson("Pessoa $it") }
        assertEquals(Chores.MAX_PEOPLE, b.snapshot().people.size)
    }

    @Test fun onlyTodayAndEditDaysBeforeCanBeMarked() {
        val b = board(chore("a", Cadence.NEEDED))
        assertFalse(b.mark("a", sunday.plusDays(1), sunday, true))
        assertFalse(b.mark("a", sunday.minusDays(Chores.EDIT_DAYS + 1), sunday, true))
        assertTrue(b.mark("a", sunday.minusDays(Chores.EDIT_DAYS), sunday, true))
        assertTrue(b.mark("a", sunday.minusDays(Chores.EDIT_DAYS), sunday, false))
        assertTrue(b.mark("a", sunday.minusDays(2), sunday, true))
        assertTrue(b.mark("a", sunday.minusDays(2), sunday, false))
        assertNull(b.last("a"))
        assertFalse(b.mark("nope", sunday, sunday, true))
        assertFalse(b.mark("a", sunday, sunday, true, by = "ana"))
    }

    @Test fun historyOlderThanTwoYearsIsForgottenButTheLastTimeStays() {
        val b = board(chore("a", Cadence.EVERY), chore("g", Cadence.NEEDED))
        val start = sunday.minusDays(Chores.KEEP_DAYS + 30)
        // The garage, washed once long ago
        b.mark("g", start, start, true)
        var d = start
        while (!d.isAfter(sunday)) { b.mark("a", d, d, true); d = d.plusDays(1) }
        assertEquals(Chores.KEEP_DAYS + 1, b.daysOf("a").size.toLong())
        assertEquals(sunday.minusDays(Chores.KEEP_DAYS), b.daysOf("a").first())
        b.mark("a", sunday, sunday, true)
        assertEquals(start, b.last("g"))
    }

    @Test fun schedulesAreSaidInPortuguese() {
        assertEquals("Todo dia", Schedule.describe(chore("a", Cadence.EVERY)))
        assertEquals("A cada 3 dias", Schedule.describe(chore("a", Cadence.EVERY, every = 3)))
        assertEquals("Todo sábado", Schedule.describe(chore("a", Cadence.WEEKLY, days = listOf(6))))
        assertEquals("Toda terça", Schedule.describe(chore("a", Cadence.WEEKLY, days = listOf(2))))
        assertEquals("Segunda, quarta e sexta", Schedule.describe(chore("a", Cadence.WEEKLY, days = listOf(1, 3, 5))))
        assertEquals("1º sábado do mês, a cada 2 meses", Schedule.describe(chore("a", Cadence.MONTHLY, every = 2, days = listOf(6))))
        assertEquals("1ª segunda do mês", Schedule.describe(chore("a", Cadence.MONTHLY, days = listOf(1))))
        assertEquals("Quando precisar", Schedule.describe(chore("a", Cadence.NEEDED)))
    }

    @Test fun theFirstOpeningWritesTheDefaultPlanAndItSurvivesARestart() {
        val f = File.createTempFile("chores", ".json").apply { delete() }
        val store = ChoresStore(f)
        assertNull(store.load())
        val b = Chores(store.load() ?: ChorePlan.default(sunday).also(store::save), store::save)
        b.mark("c1", sunday, sunday, true)
        val again = Chores(store.load()!!)
        assertEquals(setOf(sunday), again.daysOf("c1"))
        assertEquals(ChoresData.VERSION, again.snapshot().version)
        assertTrue(f.readText().contains("\"version\":${ChoresData.VERSION}"))
    }

    @Test fun aFileThatCannotBeReadIsSetAsideNotWrittenOver() {
        val dir = createTempDir()
        val f = File(dir, "chores.json")
        // Broken, and then one from a newer app
        for (text in listOf("{ not json", """{"version":${ChoresData.VERSION + 1},"people":[]}""")) {
            f.writeText(text)
            assertNull(ChoresStore(f).load())
            assertFalse(f.exists())
            assertEquals(text, File(dir, "chores.json.bad").readText())
        }
        dir.deleteRecursively()
    }

    @Test fun theSiteChecksInAndEditsOverHttp() {
        val b = Chores(ChorePlan.default(sunday))
        val s = ChoresServer(b, { "<html></html>" }, { sunday }, port = 0).apply { start(5000, false) }
        try {
            fun post(path: String, body: String): Pair<Int, String> {
                val c = URL("http://127.0.0.1:${s.listeningPort}$path").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
                val code = c.responseCode
                return code to (if (code == 200) c.inputStream else c.errorStream)?.readBytes()?.decodeToString().orEmpty()
            }
            val (code, body) = post("/done", """{"id":"c1","done":true,"by":"jean"}""")
            assertEquals(200, code)
            assertTrue(body.contains(""""doneToday":true,"doneBy":"jean""""))
            assertTrue(body.contains(""""soon":["""))
            assertEquals(400, post("/done", """{"id":"nobody"}""").first)
            val (c2, b2) = post("/chore", """{"who":["emmily","jean"],"title":"Lavar o carro","cadence":"weekly","days":[6]}""")
            assertEquals(200, c2)
            assertTrue(b2.contains(""""when":"Todo sábado""""))
            val id = b.snapshot().chores.last().id
            assertEquals(listOf("emmily", "jean"), b.chore(id)!!.who)
            // A single name is accepted too
            assertEquals(200, post("/chore", """{"id":"$id","who":"emmily","title":"Lavar o carro","cadence":"every","every":5}""").first)
            assertEquals(Cadence.EVERY, b.chore(id)!!.cadence)
            assertEquals(400, post("/chore", """{"who":"emmily","title":"x","cadence":"sometimes"}""").first)
            assertEquals(200, post("/remove", """{"id":"$id"}""").first)
            assertNull(b.chore(id))
            assertEquals(400, post("/remove", """{"id":"$id"}""").first)
            // People: added with a colour, renamed, removed
            val (c3, b3) = post("/people", """{"name":"Ana"}""")
            assertEquals(200, c3)
            assertTrue(b3.contains(""""name":"Ana","color":"#"""))
            val ana = b.snapshot().people.last().id
            assertEquals(200, post("/people", """{"id":"$ana","name":"Ana Clara"}""").first)
            assertEquals(200, post("/people", """{"remove":"$ana"}""").first)
            assertEquals(400, post("/people", """{"remove":"jean"}""").first)
        } finally { s.stop() }
    }
}
