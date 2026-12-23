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

package com.davils.kortex.core.internal

import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.Violation
import com.davils.kore.core.validation.violation.ViolationPath

internal class Refusals {
    private val found: MutableList<Refusal> = mutableListOf()

    val all: List<Refusal> get() = found

    val isEmpty: Boolean get() = found.isEmpty()

    fun add(path: ViolationPath, problem: Problem) {
        found += Refusal(path = path, violations = problem.violations)
    }

    fun reserve(block: String, kept: Map<String, Boolean>) {
        val replaced = kept.filterValues { isKept -> !isKept }
        replaced.keys.forEach { value ->
            add(path = ViolationPath.named(block).name(value), problem = Problem.RESERVED)
        }
    }

    fun <T : Any> contained(path: ViolationPath, isShown: (Violation) -> Boolean = { true }, block: () -> T): T? = try {
        block()
    } catch (refusal: ValidationException) {
        found += Refusal(path = path, violations = refusal.report.violations.filter(isShown))
        null
    }

    class Refusal(val path: ViolationPath, val violations: List<Violation>)
}
