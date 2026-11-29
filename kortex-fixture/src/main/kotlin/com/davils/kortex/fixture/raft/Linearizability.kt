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

package com.davils.kortex.fixture.raft

private const val MAX_OPERATIONS: Int = 62

public object Linearizability {
    public fun check(history: List<Operation>): List<String> {
        val relevant = history.filter { operation ->
            !operation.isFailed &&
                (operation.completed != null || operation.isWrite)
        }
        return relevant.groupBy { operation -> operation.key }.mapNotNull { (key, operations) ->
            "key $key is not linearizable: $operations".takeUnless { isLinearizable(operations) }
        }
    }

    private fun isLinearizable(operations: List<Operation>): Boolean {
        require(operations.size <= MAX_OPERATIONS) { "At most $MAX_OPERATIONS operations of one key can be checked" }
        val required = operations.indices
            .filter { index -> operations[index].completed != null }
            .fold(0L) { mask, index -> mask or (1L shl index) }
        return Search(operations, required).run()
    }

    private class Search(private val operations: List<Operation>, private val required: Long) {
        private val seen: MutableSet<Pair<Long, String?>> = hashSetOf()

        fun run(): Boolean = visit(done = 0L, value = null)

        private fun visit(done: Long, value: String?): Boolean {
            val isComplete = done and required == required
            if (isComplete || !seen.add(done to value)) return isComplete
            return candidates(done).any { index -> step(done, value, index) }
        }

        private fun step(done: Long, value: String?, index: Int): Boolean {
            val operation = operations[index]
            val next = done or (1L shl index)
            val isConsistent = operation.isWrite || operation.value == value
            return isConsistent && visit(next, operation.value.takeIf { operation.isWrite } ?: value)
        }

        private fun candidates(done: Long): List<Int> {
            val open = operations.indices.filter { index -> done and (1L shl index) == 0L }
            val earliest = open.mapNotNull { index -> operations[index].completed }.minOrNull() ?: Long.MAX_VALUE
            return open.filter { index -> operations[index].invoked <= earliest }
        }
    }
}
