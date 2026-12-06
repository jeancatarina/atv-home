package dev.jean.atvhome.chores

import android.content.Context
import android.util.Log
import dev.jean.atvhome.social.net.LanServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDate

/**
 * The chores board and its site, shared by the screen on the TV, the Home panel and the phones. Like
 * the devotional's, it lives with the app process; [dev.jean.atvhome.devotional.DevotionalService]
 * keeps that process (and its wake lock the CPU) up while the TV is in standby.
 */
object ChoresHost {
    private const val TAG = "Chores"
    private var board: Chores? = null
    private var server: ChoresServer? = null
    private val tick = MutableStateFlow(0)

    /** Bumps whenever the board changes, so the TV redraws when a phone checks in or edits. */
    val changes: StateFlow<Int> = tick

    /** The first time, the house's split as it was agreed ([ChorePlan.default]) is written to the file. */
    @Synchronized
    fun board(context: Context): Chores = board ?: run {
        val store = ChoresStore(File(context.applicationContext.filesDir, "chores.json"))
        val data = store.load() ?: ChorePlan.default(LocalDate.now()).also(store::save)
        Chores(data) { next -> store.save(next); tick.value++ }.also { board = it }
    }

    /** The site's address on the home network, or null when it is not running. */
    val url: String? get() = server?.url

    @Synchronized
    fun start(context: Context) {
        if (server != null) return
        val app = context.applicationContext
        val s = ChoresServer(board(app), { app.assets.open("chores.html").bufferedReader().use { it.readText() } }, { LocalDate.now() })
        runCatching { s.start(5_000, false) }
            .onSuccess { server = s; tick.value++ }
            .onFailure { Log.w(TAG, "could not open the site", it) }
    }

    @Synchronized
    fun stop() {
        server?.stop(); server = null
    }

    val lanIp: String? get() = LanServer.localIp()

    private const val PREFS = "chores"
    private const val ON_HOME = "onHome"
    private var onHome: MutableStateFlow<Boolean>? = null

    /** Whether Home shows what each one still owes today (on unless switched off in the Central). */
    @Synchronized
    fun onHome(context: Context): StateFlow<Boolean> = onHome ?: MutableStateFlow(
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ON_HOME, true),
    ).also { onHome = it }

    @Synchronized
    fun setOnHome(context: Context, show: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ON_HOME, show).apply()
        (onHome(context) as MutableStateFlow).value = show
    }
}
