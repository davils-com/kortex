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

package com.davils.kortex.core.launch.internal

import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.SectionProblem
import java.util.concurrent.CopyOnWriteArraySet

internal class Findings {
    private val foundErrors: MutableSet<String> = CopyOnWriteArraySet()
    private val foundWarnings: MutableSet<String> = CopyOnWriteArraySet()

    val errors: List<String> get() = foundErrors.toList()

    val warnings: List<String> get() = foundWarnings.toList()

    val isClean: Boolean get() = foundErrors.isEmpty()

    fun error(text: String) {
        foundErrors += text
    }

    fun warning(text: String) {
        foundWarnings += text
    }

    fun diagnostic(place: String, diagnostic: ConfigDiagnostic, isError: Boolean = diagnostic.isError) {
        val text = "$place: ${diagnostic.message} [${diagnostic.code.value}]"
        if (isError) error(text)
        if (!isError) warning(text)
    }

    fun failure(failure: SectionFailure) {
        failure.problems.forEach { problem -> problem(failure.section, problem) }
    }

    private fun problem(section: String, problem: SectionProblem) {
        val place = "/$section${problem.at}"
        when (problem) {
            is SectionProblem.Material -> {
                error("$place: the key material cannot be loaded (${problem.failure})")
            }

            is SectionProblem.Refused -> {
                problem.violations.forEach { violation ->
                    error("$place: ${violation.path} ${violation.message} [${violation.code.value}]")
                }
            }

            is SectionProblem.SharedAnchors -> {
                error("$place: vouches for several trust domains at once; name the anchors of each in domainAnchors")
            }

            is SectionProblem.Unbound -> {
                error("$place: names what the code of the application does not bind")
            }
        }
    }
}
