package dev.jean.atvhome.ui.chores

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import dev.jean.atvhome.chores.Chores
import dev.jean.atvhome.chores.ChoresHost
import dev.jean.atvhome.chores.Due
import dev.jean.atvhome.chores.Housemate
import dev.jean.atvhome.ui.theme.Tv
import kotlinx.coroutines.delay
import java.time.LocalDate

internal val Brass = Color(0xFFC9A96B)
internal val Late = Color(0xFFD98B7A)

/** Each person's colour, saved with them ("#RRGGBB"); one from the palette when it is missing or unreadable. */
internal fun colorOf(p: Housemate, index: Int): Color {
    val hex = p.color.removePrefix("#").toLongOrNull(16)?.takeIf { p.color.length == 7 }
        ?: Chores.PALETTE[index % Chores.PALETTE.size].removePrefix("#").toLong(16)
    return Color(0xFF000000L or hex)
}

/** Everyone's colour by id; someone no longer in the house (an old check-in) is drawn in brass. */
internal fun colors(people: List<Housemate>): Map<String, Color> = people.withIndex().associate { (i, p) -> p.id to colorOf(p, i) }

internal fun Map<String, Color>.of(id: String): Color = this[id] ?: Brass

/** What each person still owes today, in the order they are listed. */
data class Owed(val person: Housemate, val color: Color, val chores: List<Due>, val today: LocalDate)

internal fun owedToday(board: Chores, today: LocalDate): List<Owed> {
    val pending = board.pending(today)
    return board.snapshot().people.mapIndexed { i, p -> Owed(p, colorOf(p, i), pending.filter { it.person == p.id }, today) }
}

/** Today's chores for Home: redrawn when a phone checks in and when the day turns. */
@Composable
fun rememberChoresToday(): List<Owed> {
    val context = LocalContext.current
    val board = remember { ChoresHost.board(context) }
    val version by ChoresHost.changes.collectAsState()
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); today = LocalDate.now() } }
    return remember(version, today) { owedToday(board, today) }
}

/**
 * Under the clock on Home: one quiet pill per person who still owes something today, styled like the
 * devotional's reminder. The most urgent chore by name (the latest comes first) and how many more,
 * so nobody forgets without Home turning into a list. No focus; nothing at all when everything is done.
 */
@Composable
fun ChoresPanel(owed: List<Owed>, modifier: Modifier = Modifier) {
    val left = owed.filter { it.chores.isNotEmpty() }
    if (left.isEmpty()) return
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        left.forEach { o ->
            val first = o.chores.first()
            Row(
                Modifier
                    .widthIn(max = 340.dp)
                    .background(Color.Black.copy(alpha = 0.32f), RoundedCornerShape(50))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(start = 11.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).background(o.color, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(o.person.name, style = Tv.Meta.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
                Spacer(Modifier.width(7.dp))
                Text(
                    first.chore.title, style = Tv.Meta, color = if (first.lateDays(o.today) > 0) Late else Tv.Secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (o.chores.size > 1) {
                    Spacer(Modifier.width(7.dp))
                    Text("+${o.chores.size - 1}", style = Tv.Meta, color = Tv.Tertiary, maxLines = 1)
                }
            }
        }
    }
}
