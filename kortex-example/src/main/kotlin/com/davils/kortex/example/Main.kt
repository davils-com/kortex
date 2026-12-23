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

package com.davils.kortex.example

import kotlin.system.exitProcess

private fun show(exit: RoleExit) {
    print(exit.output)
    System.err.print(exit.errors)
}

/**
 * Runs one role of the example mesh: a control plane, an agent for one topic or the operator.
 *
 * @param arguments the role, followed by the options of its launch.
 * @since 1.0.0
 */
public suspend fun main(arguments: Array<String>) {
    val exit = run(arguments = arguments.toList(), report = ::show)
    show(exit)
    exitProcess(exit.code)
}
