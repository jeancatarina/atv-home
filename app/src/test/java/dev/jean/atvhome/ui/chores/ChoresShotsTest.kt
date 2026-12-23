package dev.jean.atvhome.ui.chores

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.tv.material3.Text
import com.github.takahirom.roborazzi.captureRoboImage
import dev.jean.atvhome.chores.ChoresHost
import dev.jean.atvhome.devotional.Reminder
import dev.jean.atvhome.ui.components.PillButton
import dev.jean.atvhome.ui.devotional.DevotionalReminder
import dev.jean.atvhome.ui.theme.InicioTheme
import dev.jean.atvhome.ui.theme.Tv
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi", application = android.app.Application::class)
class ChoresShotsTest {
    @get:Rule val rule = createComposeRule()

    private fun someDone() {
        val board = ChoresHost.board(ApplicationProvider.getApplicationContext())
        val today = LocalDate.now()
        // Jean cleaned up after Afonso; Emmily did the laundry
        board.mark("c1", today, today, true)
        board.snapshot().chores.firstOrNull { it.title.startsWith("Lavar, estender") }?.let { board.mark(it.id, today, today, true) }
    }

    @Test fun week() {
        someDone()
        rule.setContent { InicioTheme { ChoresScreen() } }
        rule.onRoot().captureRoboImage("build/shots/tarefas-semana.png")
        rule.onNodeWithText("Próxima").performSemanticsAction(SemanticsActions.OnClick)
        rule.onRoot().captureRoboImage("build/shots/tarefas-proxima.png")
        rule.onNodeWithText("Mês").performSemanticsAction(SemanticsActions.OnClick)
        rule.onRoot().captureRoboImage("build/shots/tarefas-mes.png")
        rule.onNodeWithText("Cofrinho").performSemanticsAction(SemanticsActions.OnClick)
        rule.onRoot().captureRoboImage("build/shots/tarefas-cofrinho.png")
    }

    @Test fun bigHouse() {
        // Four people and one chore going round between them: the TV lists them one line each
        val board = ChoresHost.board(ApplicationProvider.getApplicationContext())
        val today = LocalDate.now()
        val ana = board.addPerson("Ana")!!
        val bia = board.addPerson("Bia")!!
        val louca = board.save(dev.jean.atvhome.chores.Chore("", listOf("jean", "emmily", ana.id, bia.id), "Lavar a louça", dev.jean.atvhome.chores.Cadence.EVERY), today)!!
        board.save(dev.jean.atvhome.chores.Chore("", listOf(bia.id), "Arrumar o quarto", dev.jean.atvhome.chores.Cadence.WEEKLY, days = (1..7).toList()), today)
        try {
            rule.setContent {
                InicioTheme {
                    Box(Modifier.fillMaxSize()) {
                        ChoresScreen()
                        ChoresPanel(rememberChoresToday(), Modifier.align(Alignment.BottomEnd).padding(24.dp))
                    }
                }
            }
            rule.onRoot().captureRoboImage("build/shots/tarefas-casa-grande.png")
        } finally {
            board.remove(louca.id)
            board.snapshot().chores.filter { it.who == listOf(bia.id) }.forEach { board.remove(it.id) }
            board.removePerson(ana.id); board.removePerson(bia.id)
        }
    }

    @Test fun home() {
        someDone()
        rule.setContent {
            InicioTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF15221B))) {
                    Row(Modifier.padding(start = 48.dp, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Buscar", {}, iconVector = Icons.Rounded.Search)
                        PillButton("Assistir", {}, iconVector = Icons.Rounded.PlayArrow)
                        PillButton("Social", {}, iconVector = Icons.Rounded.Groups)
                        PillButton("Devocional", {}, iconVector = Icons.Rounded.MenuBook)
                        PillButton("Tarefas", {}, iconVector = Icons.Rounded.Checklist)
                        PillButton("Central", {}, iconVector = Icons.Rounded.Settings)
                    }
                    Text("20:41", style = Tv.Clock, color = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 48.dp))
                    Column(Modifier.align(Alignment.TopEnd).padding(top = 68.dp, end = 48.dp), horizontalAlignment = Alignment.End) {
                        DevotionalReminder(Reminder.Missing(listOf("Emmily")))
                        ChoresPanel(rememberChoresToday(), Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        rule.onRoot().captureRoboImage("build/shots/tarefas-home.png")
    }
}
