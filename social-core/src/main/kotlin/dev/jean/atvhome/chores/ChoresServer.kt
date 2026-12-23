package dev.jean.atvhome.chores

import dev.jean.atvhome.social.net.LanServer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate

/**
 * The chores site on the home network: open it on any phone, say who you are, tap what you did.
 * The same page adds, edits and removes chores and people. No accounts and no cloud; the board is
 * the file [Chores] saves.
 */
class ChoresServer(
    private val board: Chores,
    private val page: () -> String,
    private val today: () -> LocalDate = { LocalDate.now() },
    port: Int = PORT,
) : LanServer(port) {

    override fun route(session: IHTTPSession): Response = when (session.uri) {
        "/" -> html(page())
        "/state" -> jsonResponse(stateJson())
        "/done" -> {
            val b = jsonBody(session)
            val date = b.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today()
            val done = (b["done"] as? JsonPrimitive)?.booleanOrNull ?: true
            ok(board.mark(b.str("id").orEmpty(), date, today(), done, b.str("by")))
        }
        "/chore" -> {
            val b = jsonBody(session)
            val cadence = Cadence.entries.firstOrNull { it.name.equals(b.str("cadence"), ignoreCase = true) }
            // "who" is the turn order; a single id is accepted too
            val who = (b["who"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content } ?: listOfNotNull(b.str("who"))
            val input = cadence?.let {
                Chore(
                    id = b.str("id").orEmpty(), who = who, title = b.str("title").orEmpty(), cadence = it,
                    every = (b["every"] as? JsonPrimitive)?.intOrNull ?: 1,
                    days = (b["days"] as? JsonArray)?.mapNotNull { d -> (d as? JsonPrimitive)?.intOrNull } ?: emptyList(),
                    start = b.str("start"),
                )
            }
            ok(input != null && board.save(input, today()) != null)
        }
        "/remove" -> ok(board.remove(jsonBody(session).str("id").orEmpty()))
        "/people" -> {
            val b = jsonBody(session)
            val remove = b.str("remove")
            val id = b.str("id")
            ok(when {
                remove != null -> board.removePerson(remove)
                id != null -> board.renamePerson(id, b.str("name").orEmpty())
                else -> board.addPerson(b.str("name").orEmpty()) != null
            })
        }
        else -> text(Response.Status.NOT_FOUND, "")
    }

    private fun ok(done: Boolean): Response = if (done) jsonResponse(stateJson()) else text(Response.Status.BAD_REQUEST, "")

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun stateJson(): JsonObject {
        val now = today()
        val bank = board.piggyBank(now)
        val snap = board.snapshot()
        val pending = board.pending(now)
        return buildJsonObject {
            put("today", now.toString())
            put("people", buildJsonArray {
                snap.people.forEachIndexed { i, p ->
                    add(buildJsonObject {
                        put("id", p.id); put("name", p.name)
                        put("color", p.color.ifBlank { Chores.PALETTE[i % Chores.PALETTE.size] })
                        put("pending", pending.count { it.person == p.id })
                    })
                }
            })
            put("chores", buildJsonArray {
                snap.chores.forEach { c ->
                    add(buildJsonObject {
                        put("id", c.id); put("title", c.title)
                        put("who", buildJsonArray { c.who.forEach { add(JsonPrimitive(it)) } })
                        put("cadence", c.cadence.name.lowercase()); put("every", c.every)
                        put("days", buildJsonArray { c.days.forEach { add(JsonPrimitive(it)) } })
                        c.start?.let { put("start", it) }
                        put("when", Schedule.describe(c))
                        val h = board.history(c.id)
                        val by = h[now]
                        put("doneToday", by != null)
                        by?.let { put("doneBy", it) }
                        h.lastEntry()?.let { put("last", it.key.toString()); put("lastBy", it.value) }
                        val due = board.due(c, now)
                        put("due", due != null)
                        if (due != null) { put("late", due.lateDays(now)); put("turn", due.person) }
                        board.next(c, now)?.let { (d, who) -> put("next", d.toString()); if (due == null) put("turn", who) }
                        put("early", board.canDoEarly(c, now))
                        val missed = board.missed(c, now)
                        put("missed", buildJsonArray { missed.forEach { add(JsonPrimitive(it.toString())) } })
                        // Whose turn each missed day was: a chore shared in turns is only forgotten by the one it was up for
                        put("missedBy", buildJsonArray { missed.forEach { add(JsonPrimitive(board.turnOn(c, it))) } })
                        put("log", buildJsonArray {
                            h.subMap(now.minusDays(Chores.EDIT_DAYS), true, now, true).descendingMap().forEach { (d, who) ->
                                add(buildJsonObject { put("date", d.toString()); put("by", who) })
                            }
                        })
                    })
                }
            })
            // The week ahead, with whose turn each date is: a chore shared in turns can be someone else's next time
            put("soon", buildJsonArray {
                board.calendar(now.plusDays(1), now.plusDays(7), now).filter { it.status == Status.TODO }.forEach { e ->
                    add(buildJsonObject { put("date", e.date.toString()); put("id", e.chore.id); put("person", e.person) })
                }
            })
            put("bank", buildJsonObject {
                put("month", bank.month.toString())
                put("cap", bank.capCents)
                put("dayValue", bank.dayValueCents)
                put("current", buildJsonArray {
                    bank.current.forEach { b ->
                        add(buildJsonObject {
                            put("id", b.person.id)
                            put("cents", b.cents)
                            put("daysDone", b.daysDone)
                            put("daysTotal", b.daysTotal)
                        })
                    }
                })
                put("ranking", buildJsonArray {
                    bank.ranking.forEach { r ->
                        add(buildJsonObject {
                            put("id", r.person.id)
                            put("cents", r.totalCents)
                            put("wins", r.wins)
                        })
                    }
                })
                bank.ledger.lastOrNull()?.let { last ->
                    put("lastMonth", buildJsonObject {
                        put("month", last.month)
                        put("earned", buildJsonObject { last.earned.forEach { (k, v) -> put(k, v) } })
                        put("payout", buildJsonObject { last.payout.forEach { (k, v) -> put(k, v) } })
                    })
                }
            })
        }
    }

    companion object { const val PORT = 8768 }
}
