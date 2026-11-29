/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.raft.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.Snapshot

internal class RaftLog(restored: Restored, isKept: Boolean) {
    private val entries: ArrayList<Entry> = ArrayList()

    var offset: Long = restored.snapshot?.run { index.value } ?: 0L
        private set

    var offsetTerm: Long = restored.snapshot?.run { term.value } ?: 0L
        private set

    var committed: Long
        private set

    var applied: Long = offset
        private set

    var stable: Long
        private set

    val firstIndex: Long get() = offset + 1

    val lastIndex: Long get() = offset + entries.size

    val lastTerm: Long get() = entryAt(lastIndex)?.run { term.value } ?: offsetTerm

    init {
        entries += restored.entries.filter { entry -> entry.index.value > offset }
        committed = restored.hardState.commit.value
            .coerceIn(minimumValue = offset, maximumValue = lastIndex)
        stable = lastIndex.takeIf { isKept } ?: offset
    }

    fun termOf(index: Long): Long? {
        if (index == offset) return offsetTerm
        return entryAt(index)?.run { term.value }
    }

    fun entryAt(index: Long): Entry? {
        val position = index - firstIndex
        return entries.takeIf { position in 0L until entries.size }?.get(position.toInt())
    }

    fun isUpToDate(index: Long, term: Long): Boolean {
        val isAsLong = term == lastTerm && index >= lastIndex
        return term > lastTerm || isAsLong
    }

    fun maybeAppend(prevIndex: Long, prevTerm: Long, commit: Long, incoming: List<Entry>): AppendResult {
        if (termOf(prevIndex) != prevTerm) return AppendResult.Mismatch
        val conflict = incoming.firstOrNull { entry -> termOf(entry.index.value) != entry.term.value }
        conflict?.let { found -> replaceFrom(incoming.filter { entry -> entry.index >= found.index }) }
        val last = prevIndex + incoming.size
        commitTo(minOf(a = commit, b = last))
        return AppendResult.Appended(last)
    }

    fun append(entry: Entry) {
        entries += entry
    }

    fun commitTo(index: Long) {
        if (index > committed) committed = minOf(a = index, b = lastIndex)
    }

    fun maybeCommit(index: Long, term: Long): Boolean {
        val isCommitting = index > committed && termOf(index) == term
        if (isCommitting) committed = index
        return isCommitting
    }

    fun toApply(): List<Entry> {
        val first = applied + 1
        return (first..committed).mapNotNull(::entryAt)
    }

    fun appliedTo(index: Long) {
        if (index > applied) applied = index
    }

    fun unstable(): List<Entry> = entries.filter { entry -> entry.index.value > stable }

    fun stableTo(entry: Entry) {
        val isKept = termOf(entry.index.value) == entry.term.value
        if (isKept && entry.index.value > stable) stable = entry.index.value
    }

    fun entriesFrom(start: Long, maxCount: Int, maxBytes: Long): List<Entry> {
        var bytes = 0L
        val positions = (start..lastIndex).asSequence().take(maxCount)
        val available = positions.mapNotNull(::entryAt)
        val fitting = available.takeWhile { entry ->
            bytes += entry.size
            bytes == entry.size || bytes <= maxBytes
        }
        return fitting.toList()
    }

    fun restore(snapshot: Snapshot) {
        entries.clear()
        offset = snapshot.index.value
        offsetTerm = snapshot.term.value
        committed = offset
        applied = offset
        stable = offset
    }

    fun compact(index: Long) {
        val term = termOf(index) ?: return
        val dropped = (index - offset).toInt()
        entries.subList(0, dropped).clear()
        offset = index
        offsetTerm = term
    }

    private fun replaceFrom(incoming: List<Entry>) {
        val first = incoming.first().index.value
        val kept = (first - firstIndex).toInt().coerceIn(minimumValue = 0, maximumValue = entries.size)
        entries.subList(kept, entries.size).clear()
        if (first - 1 < stable) stable = first - 1
        entries += incoming
    }
}
