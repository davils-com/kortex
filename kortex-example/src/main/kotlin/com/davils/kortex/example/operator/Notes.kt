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

package com.davils.kortex.example.operator

import com.davils.kortex.core.launch.LaunchExit
import com.davils.kortex.example.RoleExit

internal class Notes {
    private val done: MutableList<String> = mutableListOf()
    private val refused: MutableList<String> = mutableListOf()

    fun note(line: String) {
        done += line
    }

    fun refuse(line: String) {
        refused += line
    }

    fun exit(exit: LaunchExit): RoleExit = exit(RoleExit(exit))

    fun exit(exit: RoleExit): RoleExit {
        val isRefused = exit.code == LaunchExit.SUCCESS && refused.isNotEmpty()
        return RoleExit(
            code = RoleExit.REFUSED.takeIf { isRefused } ?: exit.code,
            output = exit.output + textOf(done),
            errors = exit.errors + textOf(refused),
        )
    }

    override fun toString(): String = "Notes(done=${done.size}, refused=${refused.size})"

    private fun textOf(lines: List<String>): String = lines.joinToString(separator = "") { line -> "$line\n" }
}
