package dev.jean.atvhome.chores

import java.io.File
import java.time.LocalDate

/** The real chores site on this computer, for the phone page without the TV: ./gradlew :social-core:devChores */
fun main() {
    val file = File("build/chores-dev.json").apply { delete() }
    val store = ChoresStore(file)
    val board = Chores(store.load() ?: ChorePlan.default(LocalDate.now()), store::save)
    val server = ChoresServer(board, { File("app/src/main/assets/chores.html").readText() }, port = 8768)
    server.start(5000, false)
    println("up on http://127.0.0.1:8768/")
    Thread.currentThread().join()
}
