package com.dokumenku.app

import androidx.compose.runtime.mutableStateListOf

/** Riwayat undo/redo berbasis salinan dokumen. Ketikan beruntun digabung jadi satu langkah. */
class History {
    private val past = mutableStateListOf<ByteArray>()
    private val future = mutableStateListOf<ByteArray>()
    private var lastGroup: String? = null
    private var lastTime = 0L
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun record(group: String?, snapshot: () -> ByteArray) {
        val now = System.currentTimeMillis()
        if (group == null || group != lastGroup || now - lastTime > 1500) {
            past.add(snapshot())
            while (past.size > 1 && (past.size > 30 || past.sumOf { it.size.toLong() } > 30_000_000L)) past.removeAt(0)
            future.clear()
        }
        lastGroup = group
        lastTime = now
    }
    fun undo(current: ByteArray) = move(past, future, current)
    fun redo(current: ByteArray) = move(future, past, current)
    private fun move(from: MutableList<ByteArray>, to: MutableList<ByteArray>, current: ByteArray): ByteArray {
        to.add(current)
        lastGroup = null
        return from.removeAt(from.lastIndex)
    }
    fun clear() { past.clear(); future.clear(); lastGroup = null }
}
