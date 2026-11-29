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
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.ServiceIdentity
import com.davils.kortex.core.ViolationCodes
import com.davils.kortex.core.plugin.Plugin

internal class Assembly(installations: List<Installation<*, *>>, identity: ServiceIdentity) {
    private val board: ContributionBoard = ContributionBoard()
    private val reported: MutableMap<String, MutableList<Problem>> = linkedMapOf()

    val order: List<Assembled<*, *>>

    val problems: Map<String, List<Problem>>

    init {
        val assembled = uniqueOf(installations).map { installation -> installation.record(identity, board) }
        val installed = assembled.associateBy { found -> found.plugin }
        assembled.forEach(::checkSetup)
        assembled.forEach { found -> checkNeeds(found, installed) }
        order = orderOf(assembled, installed).immutableList()
        board.seal()
        problems = reported.mapValues { (_, found) -> found.immutableList() }.immutableMap()
    }

    private fun report(plugin: String, message: String, code: ViolationCode) {
        reported.getOrPut(plugin) { mutableListOf() }.add(Problem(message, code))
    }

    private fun uniqueOf(installations: List<Installation<*, *>>): List<Installation<*, *>> {
        val byName = installations.groupBy { installation -> installation.plugin.name }
        byName.filterValues { found -> found.size > 1 }.keys.forEach { name ->
            report(plugin = name, message = DUPLICATE_MESSAGE, code = ViolationCodes.DUPLICATE_PLUGIN)
        }
        return byName.values.map { found -> found.first() }
    }

    private fun checkSetup(assembled: Assembled<*, *>) {
        val failure = assembled.failure
        if (failure != null) {
            val message = "failed in its setup with " + failure::class.simpleName
            report(plugin = assembled.name, message = message, code = ViolationCodes.INVALID_SETUP)
        }
        if (assembled.startCount == 1) return
        val message = "declares ${assembled.startCount} starts, but exactly one is required"
        report(plugin = assembled.name, message = message, code = ViolationCodes.INVALID_SETUP)
    }

    private fun checkNeeds(assembled: Assembled<*, *>, installed: Map<Plugin<*, *, *>, Assembled<*, *>>) {
        val missing = assembled.needs.filter { need -> !need.isOptional && need.plugin !in installed }
        missing.forEach { need ->
            val message = "requires ${need.plugin.name}, which is not installed"
            report(plugin = assembled.name, message = message, code = ViolationCodes.MISSING_PLUGIN)
        }
    }

    private fun orderOf(
        assembled: List<Assembled<*, *>>,
        installed: Map<Plugin<*, *, *>, Assembled<*, *>>,
    ): List<Assembled<*, *>> {
        val dependencies = assembled.associateWith { found ->
            found.needs.mapNotNull { need -> installed[need.plugin] }.toSet()
        }
        val ordered = linkedSetOf<Assembled<*, *>>()
        var ready = readyOf(assembled, dependencies, ordered)
        while (ready.isNotEmpty()) {
            ordered += ready
            ready = readyOf(assembled, dependencies, ordered)
        }
        val cyclic = assembled.filter { found -> found !in ordered }
        val names = cyclic.joinToString { found -> found.name }
        val message = "requires plugins in a cycle among $names"
        cyclic.forEach { found -> report(plugin = found.name, message = message, code = ViolationCodes.PLUGIN_CYCLE) }
        return ordered.toList()
    }

    private fun readyOf(
        assembled: List<Assembled<*, *>>,
        dependencies: Map<Assembled<*, *>, Set<Assembled<*, *>>>,
        ordered: Set<Assembled<*, *>>,
    ): List<Assembled<*, *>> = assembled.filter { found ->
        found !in ordered && dependencies.getValue(found).all { dependency -> dependency in ordered }
    }

    private companion object {
        private const val DUPLICATE_MESSAGE: String = "is installed more than once"
    }
}
