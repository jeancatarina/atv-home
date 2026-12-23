package dev.jean.atvhome.ui.chores

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.jean.atvhome.chores.Cadence
import dev.jean.atvhome.chores.ChoresHost
import dev.jean.atvhome.chores.ChoresServer
import dev.jean.atvhome.chores.Entry
import dev.jean.atvhome.chores.PiggyBank
import dev.jean.atvhome.chores.Status
import dev.jean.atvhome.ui.components.Chip
import dev.jean.atvhome.ui.components.QrCode
import dev.jean.atvhome.ui.components.requestWhenReady
import dev.jean.atvhome.ui.theme.LocalAccent
import dev.jean.atvhome.ui.theme.Tv
import dev.jean.atvhome.ui.theme.screen
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.time.format.TextStyle as DateStyle

// The devotional's restraint: one brass accent, a warm off-white, quiet greys and hairlines, and one colour per person
private val Ink = Color(0xFFF3EEE4)
private val Mute = Color(0xFFA49D90)
private val Faint = Color(0xFF6F695F)
private val Hairline = Color.White.copy(alpha = 0.09f)
private val Serif = FontFamily.Serif
private val Eyebrow = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 2.4.sp)
private val Label = TextStyle(fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.6.sp)
private val EntryText = TextStyle(fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 12.sp)
private val PtBr = Locale("pt", "BR")

private enum class View { WEEK, NEXT, MONTH, BANK }

/** The house's chores on the TV: a calendar split by person, what is still owed today, and the phone's address. */
@Composable
fun ChoresScreen() {
    val context = LocalContext.current
    val board = remember { ChoresHost.board(context) }
    val version by ChoresHost.changes.collectAsState()
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); today = LocalDate.now() } }
    var view by remember { mutableStateOf(View.WEEK) }
    val owed = remember(version, today) { owedToday(board, today) }
    val bank = remember(version, today) { board.piggyBank(today) }
    val bankByPerson = remember(bank) { bank.current.associateBy { it.person.id } }
    val people = remember(version) { board.snapshot().people }
    val palette = remember(people) { colors(people) }

    // Someone checks in on a phone while the board is open: launch the full-screen piggy bank coin explosion!
    var seen by remember { mutableStateOf<Set<String>?>(null) }
    var prevCents by remember { mutableStateOf<Map<String, Int>?>(null) }
    var banner by remember { mutableStateOf<String?>(null) }
    var celebration by remember { mutableStateOf<PiggyCelebration?>(null) }
    var celebrationSeq by remember { mutableStateOf(0) }
    LaunchedEffect(version, today) {
        val doneNow = board.snapshot().chores.filter { today in board.daysOf(it.id) }
        val nowBank = board.piggyBank(today)
        val nowCents = nowBank.current.associate { it.person.id to it.cents }
        val before = seen
        val beforeCents = prevCents
        seen = doneNow.map { it.id }.toSet()
        prevCents = nowCents
        val fresh = if (before == null) emptyList() else doneNow.filter { it.id !in before }
        if (fresh.isNotEmpty()) {
            val c = fresh.last()
            val byId = board.history(c.id)[today]
            val byName = byId?.let { board.person(it)?.name }
            val gained = if (byId != null && beforeCents != null) ((nowCents[byId] ?: 0) - (beforeCents[byId] ?: 0)).coerceAtLeast(0) else 0
            val total = byId?.let { nowCents[it] } ?: 0
            val dayDone = byId != null && board.pending(today, byId).isEmpty()
            banner = (if (byName != null) "$byName fez: " else "Feito: ") + c.title +
                (if (fresh.size > 1) " e mais ${fresh.size - 1}" else "") +
                (if (gained > 0) "  ·  +${PiggyBank.formatReais(gained)}" else "")
            if (byId != null && byName != null && gained > 0) {
                celebrationSeq++
                celebration = PiggyCelebration(
                    id = celebrationSeq,
                    personName = byName,
                    choreTitle = c.title,
                    color = palette.of(byId),
                    gainedCents = gained,
                    totalCents = total,
                    capCents = nowBank.capCents,
                    dayComplete = dayDone,
                )
            }
            delay(3_100); celebration = null
            delay(4_900); banner = null
        }
    }

    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestWhenReady() }
    val url = ChoresHost.url ?: ChoresHost.lanIp?.let { "http://$it:${ChoresServer.PORT}/" }
    val qr = remember(url) { url?.let(QrCode::bitmap) }

    Box(Modifier.fillMaxSize().background(LocalAccent.current.screen())) {
        Column(Modifier.fillMaxSize().padding(horizontal = Tv.Edge, vertical = 28.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("TAREFAS", style = Eyebrow, color = Brass)
                Spacer(Modifier.height(6.dp))
                Text(dateLine(today), style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 32.sp), color = Ink)
                Spacer(Modifier.height(6.dp))
                val b = banner
                if (b != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = Brass)
                    Spacer(Modifier.width(6.dp))
                    Text(b, style = Tv.Meta, color = Brass, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else Text(subtitle(owed), style = Tv.Meta, color = Mute)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip("Esta semana", view == View.WEEK, { view = View.WEEK }, Modifier.focusRequester(first))
                    Chip("Próxima", view == View.NEXT, { view = View.NEXT })
                    Chip("Mês", view == View.MONTH, { view = View.MONTH })
                    Chip("Cofrinho", view == View.BANK, { view = View.BANK })
                }
            }
            Column(Modifier.padding(start = 24.dp).width(300.dp)) {
                Text("FALTA HOJE", style = Label, color = Brass)
                Spacer(Modifier.height(8.dp))
                // Two people get two lines each; a bigger house gets one line per person, so it always fits
                val compact = owed.size > 2
                owed.forEach { o ->
                    val what = if (o.chores.isEmpty()) "Tudo feito" else o.chores.joinToString("  ·  ") { it.chore.title }
                    val tone = if (o.chores.isEmpty()) Brass else Mute
                    val cents = bankByPerson[o.person.id]?.cents ?: 0
                    Row(Modifier.padding(bottom = if (compact) 4.dp else 7.dp), verticalAlignment = if (compact) Alignment.CenterVertically else Alignment.Top) {
                        Box(Modifier.padding(top = if (compact) 0.dp else 4.dp).size(7.dp).background(o.color, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        if (compact) {
                            Text(o.person.name, style = Tv.Caption.copy(fontWeight = FontWeight.SemiBold), color = Ink, maxLines = 1)
                            Spacer(Modifier.width(6.dp))
                            Text(PiggyBank.formatReais(cents), style = Tv.Caption.copy(fontWeight = FontWeight.Medium), color = Brass, maxLines = 1)
                            Spacer(Modifier.width(8.dp))
                            Text(what, style = Tv.Caption, color = tone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(o.person.name, style = Tv.Meta.copy(fontWeight = FontWeight.SemiBold), color = Ink, modifier = Modifier.weight(1f))
                                Text(PiggyBank.formatReais(cents), style = Tv.Caption.copy(fontWeight = FontWeight.SemiBold), color = Brass)
                            }
                            Text(what, style = Tv.Caption, color = tone, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Column(Modifier.padding(start = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(104.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
                    if (qr != null) Image(qr.asImageBitmap(), "QR code", filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
                    else Text("…", style = Tv.Title, color = Color.Black)
                }
                Spacer(Modifier.height(6.dp))
                Text("NO CELULAR", style = Label, color = Brass)
                Text(url?.removePrefix("http://")?.removeSuffix("/") ?: "Site fora do ar", style = Tv.Caption, color = Faint)
            }
        }
        Spacer(Modifier.height(16.dp))
        when (view) {
            View.WEEK, View.NEXT -> {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(if (view == View.NEXT) 1 else 0)
                val entries = remember(version, today, monday) { board.calendar(monday, monday.plusDays(6), today) }
                Week(monday, today, entries, people.map { it.id }, palette)
            }
            View.MONTH -> {
                val month = YearMonth.from(today)
                val from = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val to = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                val entries = remember(version, today) { board.calendar(from, to, today) }
                Month(month, from, to, today, entries, palette)
            }
            View.BANK -> BankView(bank, people.associate { it.id to it.name }, palette)
        }
        }
        celebration?.let { PiggyExplosionOverlay(it) }
    }
}

private fun dateLine(d: LocalDate): String =
    d.dayOfWeek.getDisplayName(DateStyle.FULL, PtBr).replaceFirstChar { it.uppercase() } + ", " + d.dayOfMonth + " de " + d.month.getDisplayName(DateStyle.FULL, PtBr)

private fun subtitle(owed: List<Owed>): String {
    val left = owed.filter { it.chores.isNotEmpty() }
    return when {
        owed.isEmpty() -> "Ninguém na casa ainda"
        left.isEmpty() -> "Hoje está tudo feito"
        else -> "Falta hoje: " + left.joinToString(" · ") { "${it.person.name} ${it.chores.size}" }
    }
}

/** A week, Monday to Sunday: each day lists its chores, each one with its person's colour. */
@Composable
private fun Week(monday: LocalDate, today: LocalDate, entries: List<Entry>, order: List<String>, palette: Map<String, Color>) {
    val byDay = entries.groupBy { it.date }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0..6) {
            val day = monday.plusDays(i.toLong())
            val isToday = day == today
            val list = byDay[day].orEmpty().sortedBy { order.indexOf(it.person).let { o -> if (o < 0) order.size else o } }
            Column(
                Modifier.weight(1f).fillMaxHeight()
                    .background(if (isToday) Color.White.copy(alpha = 0.05f) else Color.Transparent, RoundedCornerShape(8.dp))
                    .padding(horizontal = 5.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(day.dayOfWeek.getDisplayName(DateStyle.SHORT, PtBr).trimEnd('.').uppercase(), style = Label, color = if (isToday) Brass else Faint)
                    Spacer(Modifier.width(6.dp))
                    Text("${day.dayOfMonth}", style = TextStyle(fontFamily = Serif, fontSize = 18.sp, lineHeight = 20.sp), color = if (isToday) Brass else if (day.isBefore(today)) Mute else Ink)
                }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(if (isToday) Brass.copy(alpha = 0.6f) else Hairline))
                Spacer(Modifier.height(6.dp))
                val max = 9
                list.take(if (list.size > max) max - 1 else max).forEach { EntryRow(it, palette.of(it.person)) }
                if (list.size > max) Text("+${list.size - max + 1}", style = EntryText, color = Faint, modifier = Modifier.padding(start = 7.dp))
            }
        }
    }
}

@Composable
private fun EntryRow(e: Entry, color: Color) {
    val (text, deco) = when (e.status) {
        Status.DONE -> Faint to TextDecoration.LineThrough
        Status.TODO -> Ink to null
        Status.LATE -> Late to null
        Status.MISSED -> Faint to null
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 1.dp).width(3.dp).height(22.dp).background(if (e.status == Status.DONE || e.status == Status.MISSED) color.copy(alpha = 0.4f) else color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(5.dp))
        Text(
            (if (e.status == Status.DONE) "✓ " else "") + e.chore.title,
            style = EntryText.copy(textDecoration = deco), color = text, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The month: one dot per chore on its day (the every-day ones left out), filled when done. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Month(month: YearMonth, from: LocalDate, to: LocalDate, today: LocalDate, entries: List<Entry>, palette: Map<String, Color>) {
    val byDay = entries.filter { !(it.chore.cadence == Cadence.EVERY && it.chore.every == 1) }.groupBy { it.date }
    val weeks = ((to.toEpochDay() - from.toEpochDay() + 1) / 7).toInt()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth()) {
            for (i in 0..6) Text(
                DayOfWeek.of(i + 1).getDisplayName(DateStyle.SHORT, PtBr).trimEnd('.').uppercase(), style = Label, color = Faint,
                modifier = Modifier.weight(1f).padding(start = 6.dp, bottom = 4.dp),
            )
        }
        for (w in 0 until weeks) {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                for (i in 0..6) {
                    val day = from.plusDays((w * 7 + i).toLong())
                    val inMonth = YearMonth.from(day) == month
                    Column(
                        Modifier.weight(1f).fillMaxHeight().padding(2.dp)
                            .then(if (day == today) Modifier.border(1.dp, Brass.copy(alpha = 0.7f), RoundedCornerShape(6.dp)) else Modifier.background(Color.White.copy(alpha = if (inMonth) 0.03f else 0f), RoundedCornerShape(6.dp)))
                            .padding(horizontal = 5.dp, vertical = 3.dp),
                    ) {
                        Text("${day.dayOfMonth}", style = TextStyle(fontFamily = Serif, fontSize = 12.sp, lineHeight = 14.sp), color = if (day == today) Brass else if (inMonth) Mute else Faint.copy(alpha = 0.5f))
                        Spacer(Modifier.height(3.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            byDay[day].orEmpty().forEach { e ->
                                val c = palette.of(e.person)
                                val m = Modifier.size(7.dp)
                                Box(
                                    when (e.status) {
                                        Status.DONE -> m.background(c.copy(alpha = 0.45f), CircleShape)
                                        Status.TODO -> m.border(1.dp, c, CircleShape)
                                        Status.LATE -> m.background(Late, CircleShape)
                                        Status.MISSED -> m.border(1.dp, Faint, CircleShape)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
