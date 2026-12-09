package com.nexlauncher.pc

import com.nexlauncher.pc.ui.launchGui
import kotlin.system.exitProcess

/**
 * No arguments opens the desktop window. Any command keeps the original CLI behaviour,
 * so scripts and the window share one engine.
 */
fun main(args: Array<String>) {
    if (args.isEmpty() || args.first() in setOf("--gui", "gui", "window")) {
        launchGui()
        return
    }
    val code = Cli().run(args.toList())
    if (code != 0) exitProcess(code)
}
