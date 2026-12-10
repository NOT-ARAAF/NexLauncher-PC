package com.nexlauncher.pc.ui

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * A live list of everything the launcher is downloading or installing.
 *
 * The engine reports real byte counts through its progress callbacks; each report is stored
 * here, so the Downloads screen shows the same numbers the engine saw. Nothing is invented:
 * a task starts when work starts and ends when the work returns or throws.
 */
class DownloadCenter {

    enum class State { RUNNING, DONE, FAILED }

    data class Task(
        val id: Long,
        val title: String,
        val detail: String,
        val done: Long,
        val total: Long,
        val state: State,
        val started: String,
        val note: String = ""
    ) {
        val percent: Int
            get() = when {
                state == State.DONE -> 100
                total <= 0L -> 0
                else -> ((done.toDouble() / total) * 100).toInt().coerceIn(0, 100)
            }
    }

    private val next = AtomicLong(1)
    private val tasks = CopyOnWriteArrayList<Task>()
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun begin(title: String): Long {
        val id = next.getAndIncrement()
        tasks += Task(id, title, "Starting", 0, 0, State.RUNNING, LocalTime.now().format(clock))
        trim()
        return id
    }

    fun progress(id: Long, detail: String, done: Long, total: Long) {
        replace(id) { it.copy(detail = detail, done = done.coerceAtLeast(0), total = total) }
    }

    fun finish(id: Long, note: String = "") {
        replace(id) { it.copy(state = State.DONE, detail = "Finished", note = note, done = it.total.coerceAtLeast(it.done)) }
    }

    fun fail(id: Long, message: String) {
        replace(id) { it.copy(state = State.FAILED, detail = "Failed", note = message) }
    }

    fun all(): List<Task> = tasks.reversed()

    fun active(): Int = tasks.count { it.state == State.RUNNING }

    fun clearFinished() {
        tasks.removeIf { it.state != State.RUNNING }
    }

    private fun replace(id: Long, change: (Task) -> Task) {
        val index = tasks.indexOfFirst { it.id == id }
        if (index >= 0) tasks[index] = change(tasks[index])
    }

    private fun trim() {
        while (tasks.size > 200) tasks.removeAt(0)
    }
}
