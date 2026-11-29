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

package com.davils.kortex.store

/**
 * A transaction: when every comparison holds, the operations of [success] run, otherwise those of [failure], all at
 * one new revision and in their order, so that a range sees what an operation before it wrote.
 *
 * A transaction must not write one key twice.
 *
 * @param compares the conditions, at most [Limits.MAX_TXN_OPERATIONS].
 * @param success the operations when every condition holds, at most [Limits.MAX_TXN_OPERATIONS].
 * @param failure the operations otherwise, at most [Limits.MAX_TXN_OPERATIONS].
 * @throws IllegalArgumentException when a list is too long.
 * @since 1.0.0
 */
public class Txn(
    compares: List<Compare>,
    success: List<Operation>,
    failure: List<Operation> = emptyList(),
) {
    /**
     * The conditions.
     *
     * @since 1.0.0
     */
    public val compares: List<Compare> = compares.toList()

    /**
     * The operations when every condition holds.
     *
     * @since 1.0.0
     */
    public val success: List<Operation> = success.toList()

    /**
     * The operations otherwise.
     *
     * @since 1.0.0
     */
    public val failure: List<Operation> = failure.toList()

    init {
        val sizes = listOf(compares.size, success.size, failure.size)
        require(sizes.all { size -> size <= Limits.MAX_TXN_OPERATIONS }) {
            "A transaction has at most ${Limits.MAX_TXN_OPERATIONS} comparisons and operations in each branch"
        }
    }

    private val fields: List<Any?> get() = listOf(compares, success, failure)

    override fun equals(other: Any?): Boolean = other is Txn && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "Txn(${compares.size} compares, ${success.size} or ${failure.size} operations)"
}
