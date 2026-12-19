package dev.cardiag.drive

/** What the clerk does on a start, all at once. */
fun DriveStore.recover() = unfinished().forEach { repair(it) }

fun DriveStore.lines(id: String) = buildList { readRaw(id) { tMs, row, from, length -> add(tMs to String(row, from, length, Charsets.US_ASCII)) } }
