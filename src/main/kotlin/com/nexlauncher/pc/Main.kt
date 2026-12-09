package com.nexlauncher.pc

import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val code = Cli().run(args.toList())
    if (code != 0) exitProcess(code)
}
