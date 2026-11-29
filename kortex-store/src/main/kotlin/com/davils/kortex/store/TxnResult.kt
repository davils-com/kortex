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
 * What a [Txn] did.
 *
 * @property revision the revision of the store after the transaction.
 * @property isSucceeded whether every comparison held, so that the operations of its success ran.
 * @param results the result of every operation that ran, in their order.
 * @since 1.0.0
 */
public class TxnResult(
    public val revision: Revision,
    public val isSucceeded: Boolean,
    results: List<OperationResult>,
) {
    /**
     * The result of every operation that ran, in their order.
     *
     * @since 1.0.0
     */
    public val results: List<OperationResult> = results.toList()

    private val fields: List<Any?> get() = listOf(revision, isSucceeded, results)

    override fun equals(other: Any?): Boolean = other is TxnResult && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "TxnResult(${revision.value}, isSucceeded=$isSucceeded)"
}
