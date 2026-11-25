package com.crushlauncher.apps

import com.crushlauncher.data.AppRow

fun toggleFavorite(favorites: List<String>, pkg: String): List<String> =
    if (pkg in favorites) favorites - pkg else favorites + pkg

/** Moves [pkg] by [delta] places, clamped at both ends. Unknown package: list unchanged. */
fun <T> moveItem(list: List<T>, item: T, delta: Int): List<T> {
    val from = list.indexOf(item)
    if (from < 0) return list
    val to = (from + delta).coerceIn(0, list.lastIndex)
    return list.toMutableList().apply { removeAt(from); add(to, item) }
}

fun moveLeft(list: List<String>, pkg: String) = moveItem(list, pkg, -1)
fun moveRight(list: List<String>, pkg: String) = moveItem(list, pkg, 1)

fun recordRecent(recents: List<String>, pkg: String, cap: Int = 12): List<String> =
    (listOf(pkg) + recents.filter { it != pkg }).take(cap)

fun toggleInRow(rows: List<AppRow>, rowId: String, pkg: String): List<AppRow> =
    rows.map { if (it.id == rowId) it.copy(packages = toggleFavorite(it.packages, pkg)) else it }

fun renameRow(rows: List<AppRow>, rowId: String, name: String): List<AppRow> =
    rows.map { if (it.id == rowId) it.copy(name = name) else it }

fun deleteRow(rows: List<AppRow>, rowId: String): List<AppRow> = rows.filter { it.id != rowId }

fun moveRow(rows: List<AppRow>, rowId: String, delta: Int): List<AppRow> {
    val row = rows.firstOrNull { it.id == rowId } ?: return rows
    return moveItem(rows, row, delta)
}
