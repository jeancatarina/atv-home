package dev.jean.atvhome.ui.chores

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import dev.jean.atvhome.chores.BankSummary
import dev.jean.atvhome.chores.MonthLedger
import dev.jean.atvhome.chores.PersonBank
import dev.jean.atvhome.chores.PiggyBank
import dev.jean.atvhome.social.Sfx
import dev.jean.atvhome.ui.theme.Tv
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.format.TextStyle as DateStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val Ink = Color(0xFFF3EEE4)
private val Mute = Color(0xFFA49D90)
private val Faint = Color(0xFF6F695F)
private val Hairline = Color.White.copy(alpha = 0.09f)
private val GoldBright = Color(0xFFFFE57F)
private val GoldRich = Color(0xFFF5B942)
private val GoldDeep = Color(0xFFC27B12)
private val Serif = FontFamily.Serif
private val Label = TextStyle(fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.6.sp)
private val PtBr = Locale("pt", "BR")

/** Event payload for the full-screen celebratory coin explosion when a phone checks in a chore. */
internal data class PiggyCelebration(
    val id: Int,
    val personName: String,
    val choreTitle: String,
    val color: Color,
    val gainedCents: Int,
    val totalCents: Int,
    val capCents: Int,
    val dayComplete: Boolean,
)

/** The monthly piggy bank duel with giant animated piggy banks, sunburst rays, crowns, and global ranking. */
@Composable
internal fun BankView(bank: BankSummary, names: Map<String, String>, palette: Map<String, Color>) {
    val monthName = bank.month.month.getDisplayName(DateStyle.FULL, PtBr)
    val sorted = bank.current.sortedByDescending { it.cents }
    val top = sorted.firstOrNull()?.cents ?: 0
    val leaders = if (top > 0) sorted.count { it.cents == top } else 0
    val heroDuel = sorted.size <= 3

    LaunchedEffect(Unit) {
        if (top > 0) Sfx.play(Sfx.Effect.COIN)
    }

    val infinite = rememberInfiniteTransition(label = "piggyLoop")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1900, easing = LinearEasing)),
        label = "wave",
    )
    val rayAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18_000, easing = LinearEasing)),
        label = "rays",
    )
    val shimmer by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(2100, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer",
    )
    val crownBob by infinite.animateFloat(
        initialValue = -3.5f,
        targetValue = 3.5f,
        animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "crown",
    )

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        Column(Modifier.weight(1.26f).fillMaxHeight()) {
            Text("COFRINHO DE ${monthName.uppercase()}  ·  META ${PiggyBank.formatReais(bank.capCents)}", style = Label, color = GoldBright)
            Spacer(Modifier.height(3.dp))
            Text(
                "Dia completo vale ${PiggyBank.formatReais(bank.dayValueCents)}  ·  Atraso reduz  ·  Maior valor leva (empate: R$ 50 cada)",
                style = Tv.Caption, color = Mute,
            )
            Spacer(Modifier.height(10.dp))
            if (heroDuel) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    sorted.forEach { b ->
                        HeroPiggyPedestal(
                            bank = b,
                            capCents = bank.capCents,
                            color = palette.of(b.person.id),
                            isLeader = top > 0 && b.cents == top,
                            isTie = leaders > 1,
                            wavePhase = wavePhase,
                            rayAngle = rayAngle,
                            shimmer = shimmer,
                            crownBob = crownBob,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sorted.forEach { b ->
                        CompactPiggyRow(
                            bank = b,
                            capCents = bank.capCents,
                            color = palette.of(b.person.id),
                            isLeader = top > 0 && b.cents == top,
                            isTie = leaders > 1,
                            wavePhase = wavePhase,
                            shimmer = shimmer,
                        )
                    }
                }
            }
        }

        Column(
            Modifier.weight(0.74f).fillMaxHeight()
                .background(Color.White.copy(alpha = 0.035f), RoundedCornerShape(14.dp))
                .border(1.dp, Hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text("RANKING ACUMULADO", style = Label, color = GoldBright)
            Spacer(Modifier.height(3.dp))
            Text("Dinheiro real ganho nos meses fechados", style = Tv.Caption, color = Mute)
            Spacer(Modifier.height(10.dp))
            bank.ranking.forEachIndexed { idx, r ->
                val c = palette.of(r.person.id)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${idx + 1}º",
                        style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 16.sp),
                        color = if (idx == 0 && r.totalCents > 0) GoldBright else Faint,
                        modifier = Modifier.width(26.dp),
                    )
                    Box(Modifier.size(8.dp).background(c, CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.person.name, style = Tv.Meta.copy(fontWeight = FontWeight.SemiBold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (r.wins > 0) {
                            Text(if (r.wins == 1) "1 mês ganho" else "${r.wins} meses ganhos", style = Tv.Caption, color = Faint)
                        }
                    }
                    Text(
                        PiggyBank.formatReais(r.totalCents),
                        style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                        color = if (r.totalCents > 0) GoldBright else Mute,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
            Spacer(Modifier.height(10.dp))
            Text("MESES FECHADOS", style = Label, color = Brass)
            Spacer(Modifier.height(6.dp))
            if (bank.ledger.isEmpty()) {
                Text(
                    "O primeiro prêmio fecha no fim do mês. Quem tiver o maior valor leva; empate dá R$ 50,00 pra cada.",
                    style = Tv.Caption, color = Mute,
                )
            } else {
                bank.ledger.takeLast(4).reversed().forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(ledgerMonthLabel(m), style = Tv.Caption.copy(fontWeight = FontWeight.SemiBold), color = Mute, modifier = Modifier.width(68.dp))
                        Text(ledgerSummary(m, names), style = Tv.Caption, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Giant side-by-side pedestal card for the main 2-3 person duel on the TV. */
@Composable
private fun HeroPiggyPedestal(
    bank: PersonBank,
    capCents: Int,
    color: Color,
    isLeader: Boolean,
    isTie: Boolean,
    wavePhase: Float,
    rayAngle: Float,
    shimmer: Float,
    crownBob: Float,
    modifier: Modifier = Modifier,
) {
    val targetRatio = (bank.cents.toFloat() / capCents.coerceAtLeast(1)).coerceIn(0f, 1f)
    val fillAnim = remember(bank.person.id) { Animatable(0f) }
    val centsAnim = remember(bank.person.id) { Animatable(0f) }
    val celebrate = remember(bank.person.id) { Animatable(0f) }
    val bounce = remember(bank.person.id) { Animatable(0f) }
    var lastSeen by remember(bank.person.id) { mutableIntStateOf(-1) }
    var deltaCents by remember(bank.person.id) { mutableIntStateOf(0) }

    LaunchedEffect(bank.cents) {
        val prev = lastSeen
        lastSeen = bank.cents
        deltaCents = if (prev >= 0 && bank.cents > prev) bank.cents - prev else 0
        val shouldCelebrate = bank.cents > 0 && (prev < 0 || bank.cents > prev)
        launch {
            fillAnim.animateTo(targetRatio, spring(dampingRatio = 0.34f, stiffness = Spring.StiffnessVeryLow))
        }
        launch {
            centsAnim.animateTo(bank.cents.toFloat(), tween(if (prev < 0) 1250 else 900, easing = FastOutSlowInEasing))
        }
        if (shouldCelebrate) {
            launch {
                celebrate.snapTo(0f)
                celebrate.animateTo(1f, tween(1600, easing = LinearEasing))
            }
            launch {
                bounce.snapTo(1f)
                bounce.animateTo(0f, spring(dampingRatio = 0.24f, stiffness = 240f))
            }
        }
    }

    val burst = celebrate.value
    val jiggle = bounce.value
    val displayedCents = centsAnim.value.roundToInt().coerceIn(0, capCents)
    val ratio = fillAnim.value.coerceIn(0f, 1f)
    val glowAlpha = if (burst in 0.01f..0.99f) sin(burst * PI).toFloat() * 0.55f else 0f
    val shakeX = sin(jiggle * PI * 4.0).toFloat() * 5f * jiggle

    Box(
        modifier
            .graphicsLayer { translationX = shakeX }
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (isLeader) GoldRich.copy(alpha = 0.14f + glowAlpha * 0.22f) else Color.White.copy(alpha = 0.04f),
                        Color.White.copy(alpha = 0.025f),
                    ),
                ),
            )
            .border(
                width = if (isLeader || glowAlpha > 0.05f) 1.6.dp else 1.dp,
                color = if (glowAlpha > 0.05f) GoldBright.copy(alpha = 0.5f + glowAlpha * 0.5f) else if (isLeader) GoldRich.copy(alpha = 0.65f) else Hairline,
                shape = RoundedCornerShape(16.dp),
            ),
    ) {
        // Rotating golden sunburst rays behind the leader's pedestal!
        if (isLeader || glowAlpha > 0.05f) {
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.5f, size.height * 0.44f)
                val rayLen = size.maxDimension * 0.9f
                val alpha = (if (isLeader) 0.10f else 0f) + glowAlpha * 0.22f
                rotate(rayAngle, pivot = center) {
                    val rays = 12
                    for (i in 0 until rays) {
                        val a1 = (i * 2.0 * PI / rays).toFloat()
                        val a2 = a1 + (PI / rays * 0.48).toFloat()
                        val p = Path().apply {
                            moveTo(center.x, center.y)
                            lineTo(center.x + cos(a1) * rayLen, center.y + sin(a1) * rayLen)
                            lineTo(center.x + cos(a2) * rayLen, center.y + sin(a2) * rayLen)
                            close()
                        }
                        drawPath(
                            p,
                            Brush.radialGradient(
                                listOf(GoldBright.copy(alpha = alpha), Color.Transparent),
                                center = center,
                                radius = rayLen * 0.68f,
                            ),
                        )
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(color, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(bank.person.name, style = Tv.Meta.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                if (isLeader) {
                    Text(
                        if (isTie) "EMPATE" else "LIDERANDO",
                        style = Label, color = Color(0xFF1A1408),
                        modifier = Modifier.background(GoldBright, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }

            // Giant hero piggy bank centerpiece!
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                PiggyBankCanvas(
                    fillRatio = ratio,
                    color = color,
                    wavePhase = wavePhase,
                    burst = burst,
                    jiggle = jiggle,
                    showCrown = isLeader,
                    crownBob = crownBob,
                    coinCount = 16,
                    modifier = Modifier.size(width = 164.dp, height = 132.dp),
                )
                if (deltaCents > 0 && burst in 0.01f..0.95f) {
                    Text(
                        "+${PiggyBank.formatReais(deltaCents)}",
                        style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp),
                        color = GoldBright,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(y = (-4f - burst * 28f).dp)
                            .alpha((1f - burst).coerceIn(0f, 1f)),
                    )
                }
            }

            // Giant rolling Serif counter
            val popScale = 1f + (jiggle * 0.26f)
            Text(
                PiggyBank.formatReais(displayedCents),
                style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp),
                color = if (isLeader || jiggle > 0.05f) GoldBright else Ink,
                modifier = Modifier.graphicsLayer { scaleX = popScale; scaleY = popScale },
            )
            Spacer(Modifier.height(6.dp))

            // Liquid gold shimmer progress bar
            Box(
                Modifier.fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White.copy(alpha = 0.09f)),
            ) {
                if (ratio > 0f) {
                    Canvas(Modifier.fillMaxWidth(ratio).fillMaxHeight()) {
                        drawRect(Brush.horizontalGradient(listOf(color, GoldRich, GoldBright)))
                        val sweepX = size.width * shimmer
                        drawRect(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.65f), Color.Transparent),
                                startX = sweepX - 42f,
                                endX = sweepX + 42f,
                            ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Text("${bank.daysDone} de ${bank.daysTotal} dias completos", style = Tv.Caption, color = Mute)
        }
    }
}

/** Compact row for houses with 4+ people so everyone still fits on one TV screen. */
@Composable
private fun CompactPiggyRow(
    bank: PersonBank,
    capCents: Int,
    color: Color,
    isLeader: Boolean,
    isTie: Boolean,
    wavePhase: Float,
    shimmer: Float,
) {
    val targetRatio = (bank.cents.toFloat() / capCents.coerceAtLeast(1)).coerceIn(0f, 1f)
    val fillAnim = remember(bank.person.id) { Animatable(0f) }
    val centsAnim = remember(bank.person.id) { Animatable(0f) }
    val celebrate = remember(bank.person.id) { Animatable(0f) }
    val bounce = remember(bank.person.id) { Animatable(0f) }
    var lastSeen by remember(bank.person.id) { mutableIntStateOf(-1) }

    LaunchedEffect(bank.cents) {
        val prev = lastSeen; lastSeen = bank.cents
        launch { fillAnim.animateTo(targetRatio, spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessVeryLow)) }
        launch { centsAnim.animateTo(bank.cents.toFloat(), tween(900, easing = FastOutSlowInEasing)) }
        if (bank.cents > 0 && (prev < 0 || bank.cents > prev)) {
            launch { celebrate.snapTo(0f); celebrate.animateTo(1f, tween(1400, easing = LinearEasing)) }
            launch { bounce.snapTo(1f); bounce.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = 250f)) }
        }
    }
    val ratio = fillAnim.value.coerceIn(0f, 1f)
    Row(
        Modifier.fillMaxWidth()
            .background(Color.White.copy(alpha = if (isLeader) 0.07f else 0.03f), RoundedCornerShape(10.dp))
            .border(1.dp, if (isLeader) GoldRich.copy(alpha = 0.6f) else Hairline, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PiggyBankCanvas(
            fillRatio = ratio, color = color, wavePhase = wavePhase, burst = celebrate.value, jiggle = bounce.value,
            showCrown = isLeader, crownBob = 0f, coinCount = 10,
            modifier = Modifier.size(width = 62.dp, height = 50.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(bank.person.name, style = Tv.Meta.copy(fontWeight = FontWeight.SemiBold), color = Ink)
                if (isLeader) {
                    Spacer(Modifier.width(8.dp))
                    Text(if (isTie) "EMPATE" else "LIDERANDO", style = Label, color = GoldBright)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    PiggyBank.formatReais(centsAnim.value.roundToInt().coerceIn(0, capCents)),
                    style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
                    color = if (isLeader) GoldBright else Ink,
                )
            }
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.08f))) {
                if (ratio > 0f) {
                    Canvas(Modifier.fillMaxWidth(ratio).fillMaxHeight()) {
                        drawRect(Brush.horizontalGradient(listOf(color, GoldRich, GoldBright)))
                        val sweepX = size.width * shimmer
                        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), sweepX - 32f, sweepX + 32f))
                    }
                }
            }
        }
    }
}

/**
 * Full-screen cinematic coin explosion overlay when someone checks off a chore on their phone!
 * Works over ANY tab of ChoresScreen (Week, Next, Month, or Cofrinho).
 */
@Composable
internal fun PiggyExplosionOverlay(event: PiggyCelebration) {
    val progress = remember(event.id) { Animatable(0f) }
    val cardPop = remember(event.id) { Animatable(0f) }
    val infinite = rememberInfiniteTransition(label = "explosionWave")
    val wave by infinite.animateFloat(0f, (2.0 * PI).toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "w")

    LaunchedEffect(event.id) {
        Sfx.play(if (event.dayComplete) Sfx.Effect.JACKPOT else Sfx.Effect.COIN)
        launch { cardPop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 260f)) }
        progress.animateTo(1f, tween(durationMillis = 3000, easing = LinearEasing))
    }

    val t = progress.value
    val fadeOut = if (t > 0.80f) ((1f - t) / 0.20f).coerceIn(0f, 1f) else 1f
    val pop = cardPop.value.coerceIn(0f, 1.3f)
    val fillRatio = (event.totalCents.toFloat() / event.capCents.coerceAtLeast(1)).coerceIn(0f, 1f)

    Box(Modifier.fillMaxSize().alpha(fadeOut), contentAlignment = Alignment.Center) {
        // Full-screen fountain of 52 spinning golden coins + confetti ribbons + shockwaves!
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.52f

            // Subtle golden screen flash at impact
            if (t < 0.25f) {
                val flash = sin((t / 0.25f) * PI).toFloat() * 0.22f
                drawRect(Brush.radialGradient(listOf(GoldBright.copy(alpha = flash), Color.Transparent), center = Offset(cx, cy), radius = w * 0.7f))
            }

            // Double expanding golden shockwave rings
            for (ring in 0..1) {
                val rt = ((t - ring * 0.08f) / 0.45f).coerceIn(0f, 1f)
                if (rt in 0.01f..0.99f) {
                    drawCircle(
                        color = GoldBright.copy(alpha = (1f - rt) * 0.5f),
                        radius = w * (0.08f + rt * 0.48f),
                        center = Offset(cx, cy),
                        style = Stroke(width = 6f * (1f - rt) + 1f),
                    )
                }
            }

            // 52 explosive coins & golden confetti shooting out and raining down with gravity
            val particles = 52
            for (i in 0 until particles) {
                val delay = (i % 10) * 0.022f
                val pt = ((t - delay) / 0.85f)
                if (pt <= 0f || pt >= 1f) continue
                val seed = i * 137.508
                val angle = -PI / 2.0 + ((i % 13) - 6) * 0.21 + sin(seed) * 0.14
                val speed = (0.48f + (i % 7) * 0.11f) * h
                val vx = cos(angle).toFloat() * speed * 1.15f
                val vy = sin(angle).toFloat() * speed * 1.15f
                val gravity = h * 1.45f
                val px = cx + vx * pt
                val py = cy + vy * pt + 0.5f * gravity * pt * pt
                val pAlpha = (1f - (pt * pt)).coerceIn(0f, 1f)
                if (i % 3 != 0) {
                    // Spinning 3D golden coin
                    val spin = abs(cos(pt * PI * 7.0 + i)).toFloat().coerceAtLeast(0.24f)
                    val r = 7f + (i % 4) * 2.2f
                    drawOval(
                        color = GoldBright.copy(alpha = pAlpha),
                        topLeft = Offset(px - r * spin, py - r),
                        size = Size(2f * r * spin, 2f * r),
                    )
                    drawOval(
                        color = GoldDeep.copy(alpha = pAlpha * 0.9f),
                        topLeft = Offset(px - r * spin, py - r),
                        size = Size(2f * r * spin, 2f * r),
                        style = Stroke(1.6f),
                    )
                } else {
                    // Festive confetti ribbon in person's color or gold
                    val c = if (i % 2 == 0) event.color else GoldRich
                    rotate((pt * 520f + i * 33f), pivot = Offset(px, py)) {
                        drawRoundRect(
                            color = c.copy(alpha = pAlpha),
                            topLeft = Offset(px - 6f, py - 3f),
                            size = Size(12f, 6f),
                            cornerRadius = CornerRadius(2f, 2f),
                        )
                    }
                }
            }
        }

        // Center Hero Celebration Card
        Row(
            Modifier
                .graphicsLayer { scaleX = pop; scaleY = pop }
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xEE181511))
                .border(2.dp, GoldBright.copy(alpha = 0.85f), RoundedCornerShape(22.dp))
                .padding(horizontal = 28.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            PiggyBankCanvas(
                fillRatio = fillRatio,
                color = event.color,
                wavePhase = wave,
                burst = (t * 1.4f).coerceIn(0f, 1f),
                jiggle = (1f - t * 1.5f).coerceIn(0f, 1f),
                showCrown = event.dayComplete,
                crownBob = sin(wave).toFloat() * 3f,
                coinCount = 14,
                modifier = Modifier.size(width = 128.dp, height = 104.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (event.dayComplete) "DIA 100% COMPLETO!" else "COFRINHO ENCHENDO!",
                    style = Label.copy(fontSize = 11.sp, letterSpacing = 2.2.sp),
                    color = GoldBright,
                )
                Text(
                    "+${PiggyBank.formatReais(event.gainedCents)}",
                    style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 40.sp),
                    color = GoldBright,
                )
                Text(
                    "${event.personName} fez: ${event.choreTitle}",
                    style = Tv.Meta.copy(fontWeight = FontWeight.SemiBold),
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Cofrinho do mês: ${PiggyBank.formatReais(event.totalCents)} de ${PiggyBank.formatReais(event.capCents)}",
                    style = Tv.Caption,
                    color = Mute,
                )
            }
        }
    }
}

/**
 * Exaggerated animated piggy bank:
 * - Bouncy squash-and-stretch body + optional floating golden crown
 * - Sloshing liquid gold + rising golden bubbles + bobbing coins filling up inside the belly
 * - Torrent of spinning golden coins dropping into the top slot + star sparkle burst + shockwave
 */
@Composable
private fun PiggyBankCanvas(
    fillRatio: Float,
    color: Color,
    wavePhase: Float,
    burst: Float,
    jiggle: Float,
    showCrown: Boolean,
    crownBob: Float,
    coinCount: Int,
    modifier: Modifier = Modifier,
) {
    val sx = 1f + sin(jiggle * PI * 2.8).toFloat() * 0.22f * jiggle
    val sy = 1f - sin(jiggle * PI * 2.8).toFloat() * 0.19f * jiggle

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.48f
        val cy = h * 0.62f
        val rx = w * 0.35f * sx
        val ry = h * 0.28f * sy

        // Golden aura behind the piggy bank
        val auraAlpha = (fillRatio * 0.22f + if (burst in 0.01f..0.99f) sin(burst * PI).toFloat() * 0.42f else 0f).coerceIn(0f, 0.62f)
        if (auraAlpha > 0.01f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GoldBright.copy(alpha = auraAlpha), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = w * 0.56f,
                ),
                radius = w * 0.56f,
                center = Offset(cx, cy),
            )
        }

        // Shockwave ring on celebration
        if (burst in 0.04f..0.85f) {
            val t = ((burst - 0.04f) / 0.81f).coerceIn(0f, 1f)
            drawCircle(
                color = GoldBright.copy(alpha = (1f - t) * 0.65f),
                radius = rx * (0.95f + t * 0.95f),
                center = Offset(cx, cy),
                style = Stroke(width = 3.2f * (1f - t) + 0.6f),
            )
        }

        // Curly tail
        val tail = Path().apply {
            moveTo(cx - rx * 0.92f, cy - ry * 0.1f)
            cubicTo(cx - rx * 1.28f, cy - ry * 0.48f, cx - rx * 1.30f, cy + ry * 0.28f, cx - rx * 1.04f, cy + ry * 0.05f)
        }
        drawPath(tail, color.copy(alpha = 0.88f), style = Stroke(width = (w * 0.025f).coerceAtLeast(2.2f), cap = StrokeCap.Round))

        // Sturdy legs
        val legW = rx * 0.24f
        val legH = ry * 0.36f
        drawRoundRect(color.copy(alpha = 0.8f), Offset(cx - rx * 0.54f, cy + ry * 0.72f), Size(legW, legH), CornerRadius(5f, 5f))
        drawRoundRect(color.copy(alpha = 0.8f), Offset(cx + rx * 0.22f, cy + ry * 0.72f), Size(legW, legH), CornerRadius(5f, 5f))

        // Ear
        val ear = Path().apply {
            moveTo(cx + rx * 0.30f, cy - ry * 0.72f)
            lineTo(cx + rx * 0.58f, cy - ry * 1.22f)
            lineTo(cx + rx * 0.68f, cy - ry * 0.52f)
            close()
        }
        drawPath(ear, color.copy(alpha = 0.92f))

        // Body silhouette
        val bodyPath = Path().apply { addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry)) }
        drawPath(bodyPath, Color(0xFF1D1A15))

        // Clipped liquid gold + rising bubbles + bobbing coins inside the belly
        clipPath(bodyPath) {
            if (fillRatio > 0.005f) {
                val topY = (cy + ry) - (2f * ry * fillRatio)
                val amp = (3.4f + jiggle * 6.5f).coerceAtMost(ry * 0.28f)
                val wavePath = Path().apply {
                    moveTo(cx - rx, cy + ry + 6f)
                    lineTo(cx - rx, topY)
                    val steps = 18
                    for (i in 0..steps) {
                        val frac = i.toFloat() / steps
                        val x = (cx - rx) + frac * (2f * rx)
                        val y = topY + sin(wavePhase + frac * PI * 2.4).toFloat() * amp
                        lineTo(x, y)
                    }
                    lineTo(cx + rx, cy + ry + 6f)
                    close()
                }
                drawPath(
                    wavePath,
                    Brush.verticalGradient(listOf(GoldBright, GoldRich, GoldDeep), startY = topY - amp, endY = cy + ry),
                )
                // Bright crest highlight on top of the wave
                val crestPath = Path().apply {
                    val steps = 18
                    for (i in 0..steps) {
                        val frac = i.toFloat() / steps
                        val x = (cx - rx) + frac * (2f * rx)
                        val y = topY + sin(wavePhase + frac * PI * 2.4).toFloat() * amp
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                drawPath(crestPath, Color.White.copy(alpha = 0.45f), style = Stroke(width = 2f))

                // Rising champagne-gold bubbles + stacked coins inside liquid
                val insideCount = (fillRatio * 10f).roundToInt().coerceAtLeast(2)
                val coinR = (rx * 0.11f).coerceIn(2.6f, 5.5f)
                for (i in 0 until insideCount) {
                    val fx = ((i * 37 + 13) % 72) / 100f - 0.36f
                    val rise = ((wavePhase / (2.0 * PI).toFloat() + i * 0.19f) % 1f)
                    val liquidH = (cy + ry - topY).coerceAtLeast(6f)
                    val coinX = cx + fx * rx * 1.45f
                    val coinY = (cy + ry - 3f) - rise * (liquidH - 5f).coerceAtLeast(2f)
                    if (i % 2 == 0) {
                        drawCircle(GoldBright.copy(alpha = 0.9f), radius = coinR, center = Offset(coinX, coinY))
                        drawCircle(GoldDeep.copy(alpha = 0.7f), radius = coinR, center = Offset(coinX, coinY), style = Stroke(1.1f))
                    } else {
                        drawCircle(Color.White.copy(alpha = 0.48f), radius = coinR * 0.45f, center = Offset(coinX, coinY))
                    }
                }
            }
            // Glossy belly highlight
            drawOval(Color.White.copy(alpha = 0.16f), Offset(cx - rx * 0.65f, cy - ry * 0.68f), Size(rx * 0.68f, ry * 0.34f))
        }

        // Body outline
        drawPath(bodyPath, color, style = Stroke(width = (w * 0.024f).coerceAtLeast(2.2f)))

        // Snout
        val snoutW = rx * 0.34f
        val snoutH = ry * 0.56f
        val snoutX = cx + rx * 0.84f
        val snoutY = cy - snoutH * 0.42f
        drawRoundRect(color, Offset(snoutX, snoutY), Size(snoutW, snoutH), CornerRadius(snoutW * 0.45f, snoutW * 0.45f))
        val nostrilR = (snoutW * 0.14f).coerceAtLeast(1.5f)
        drawCircle(Color(0xFF191714), radius = nostrilR, center = Offset(snoutX + snoutW * 0.36f, snoutY + snoutH * 0.42f))
        drawCircle(Color(0xFF191714), radius = nostrilR, center = Offset(snoutX + snoutW * 0.68f, snoutY + snoutH * 0.42f))

        // Happy eye (curved smile-eye during big celebration, bright dot otherwise)
        val eyeX = cx + rx * 0.52f
        val eyeY = cy - ry * 0.24f
        if (jiggle > 0.15f) {
            val happy = Path().apply {
                moveTo(eyeX - rx * 0.09f, eyeY + 1f)
                quadraticTo(eyeX, eyeY - ry * 0.16f, eyeX + rx * 0.09f, eyeY + 1f)
            }
            drawPath(happy, Ink, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
        } else {
            drawCircle(Ink, radius = (rx * 0.065f).coerceAtLeast(2.1f), center = Offset(eyeX, eyeY))
        }

        // Coin slot on top of back
        drawLine(
            color = Color(0xFF0A0907),
            start = Offset(cx - rx * 0.24f, cy - ry * 0.86f),
            end = Offset(cx + rx * 0.14f, cy - ry * 0.86f),
            strokeWidth = (ry * 0.12f).coerceAtLeast(3f),
            cap = StrokeCap.Round,
        )

        // Floating golden crown above the leader!
        if (showCrown) {
            val crownW = rx * 0.56f
            val crownH = ry * 0.44f
            val crownCx = cx + rx * 0.06f
            val crownBaseY = cy - ry * 1.18f + crownBob
            val crown = Path().apply {
                moveTo(crownCx - crownW * 0.5f, crownBaseY)
                lineTo(crownCx - crownW * 0.58f, crownBaseY - crownH * 0.85f)
                lineTo(crownCx - crownW * 0.20f, crownBaseY - crownH * 0.42f)
                lineTo(crownCx, crownBaseY - crownH)
                lineTo(crownCx + crownW * 0.20f, crownBaseY - crownH * 0.42f)
                lineTo(crownCx + crownW * 0.58f, crownBaseY - crownH * 0.85f)
                lineTo(crownCx + crownW * 0.5f, crownBaseY)
                close()
            }
            drawPath(crown, Brush.verticalGradient(listOf(GoldBright, GoldRich), crownBaseY - crownH, crownBaseY))
            drawPath(crown, GoldDeep, style = Stroke(width = 1.2f))
        }

        // Exaggerated torrent of spinning golden coins falling into the slot!
        if (burst in 0.01f..0.99f) {
            val slotX = cx - rx * 0.05f
            val slotY = cy - ry * 0.88f
            val coinR = (w * 0.042f).coerceIn(4.2f, 7.2f)
            for (i in 0 until coinCount) {
                val delay = i * (0.52f / coinCount.coerceAtLeast(1))
                val localT = ((burst - delay) / 0.40f)
                if (localT in 0f..1f) {
                    val ease = localT * localT
                    val spread = ((i % 2 * 2 - 1) * (8f + (i * 7f % 26f))) * (1f - localT)
                    val coinX = slotX + spread
                    val coinY = (slotY - h * 0.56f) + ease * (h * 0.58f)
                    val spinW = abs(cos(localT * PI * 5.0 + i)).toFloat().coerceAtLeast(0.26f)
                    drawOval(GoldBright, Offset(coinX - coinR * spinW, coinY - coinR), Size(2f * coinR * spinW, 2f * coinR))
                    drawOval(GoldDeep, Offset(coinX - coinR * spinW, coinY - coinR), Size(2f * coinR * spinW, 2f * coinR), style = Stroke(1.3f))
                }
            }

            // Radiating golden 4-point star sparkles
            val sparks = 14
            for (i in 0 until sparks) {
                val sparkT = ((burst - 0.10f) / 0.78f).coerceIn(0f, 1f)
                if (sparkT in 0.01f..0.99f) {
                    val angle = (i.toDouble() / sparks) * 2.0 * PI + 0.25
                    val dist = rx * (0.90f + sparkT * 0.78f)
                    val sxPos = cx + cos(angle).toFloat() * dist
                    val syPos = cy + sin(angle).toFloat() * dist * 0.85f
                    val alpha = (1f - sparkT).coerceIn(0f, 1f)
                    val arm = (w * 0.045f * (1f - sparkT * 0.35f)).coerceAtLeast(3.5f)
                    drawLine(GoldBright.copy(alpha = alpha), Offset(sxPos - arm, syPos), Offset(sxPos + arm, syPos), strokeWidth = 2.0f)
                    drawLine(GoldBright.copy(alpha = alpha), Offset(sxPos, syPos - arm), Offset(sxPos, syPos + arm), strokeWidth = 2.0f)
                }
            }
        }
    }
}

private fun ledgerMonthLabel(m: MonthLedger): String = runCatching {
    val ym = YearMonth.parse(m.month)
    ym.month.getDisplayName(DateStyle.SHORT, PtBr).trimEnd('.').replaceFirstChar { it.uppercase() } + "/" + (ym.year % 100).toString().padStart(2, '0')
}.getOrDefault(m.month)

private fun ledgerSummary(m: MonthLedger, names: Map<String, String>): String {
    val winners = m.payout.filterValues { it > 0 }
    if (winners.isEmpty()) return "Sem prêmio"
    return if (winners.size == 1) {
        val (id, cents) = winners.entries.first()
        val who = names[id] ?: id
        "$who ganhou ${PiggyBank.formatReais(cents)}"
    } else {
        val each = winners.values.first()
        val who = winners.keys.joinToString(" e ") { names[it] ?: it }
        "Empate ($who) · ${PiggyBank.formatReais(each)} cada"
    }
}
