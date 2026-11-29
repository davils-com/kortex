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

package com.davils.kortex.core.internal.plugin

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kortex.core.plugin.ContributionKey
import com.davils.kortex.core.plugin.Contributions
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class ContributionBoard {
    private val pending: MutableMap<ContributionKey<*>, MutableList<Any>> = mutableMapOf()
    private val sealed: AtomicReference<Map<ContributionKey<*>, List<Any>>?> = AtomicReference(null)

    fun <T : Any> add(key: ContributionKey<T>, contribution: T) {
        check(sealed.load() == null) { "A plugin contributes only while its setup runs" }
        pending.getOrPut(key) { mutableListOf() }.add(contribution)
    }

    fun seal() {
        val frozen = pending.mapValues { (_, contributions) -> contributions.immutableList() }
        sealed.store(frozen.immutableMap())
    }

    fun <T : Any> view(key: ContributionKey<T>): Contributions<T> = Collected(key)

    private inner class Collected<T : Any>(private val key: ContributionKey<T>) : Contributions<T> {
        override fun all(): List<T> {
            val frozen = checkNotNull(sealed.load()) { "Contributions are complete once every setup ran" }
            @Suppress("UNCHECKED_CAST")
            return frozen[key].orEmpty() as List<T>
        }

        override fun toString(): String = "Contributions(${key.name})"
    }
}
