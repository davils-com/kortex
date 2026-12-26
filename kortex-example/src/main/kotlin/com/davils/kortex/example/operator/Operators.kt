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
import com.davils.kortex.example.people.visit
import com.davils.kortex.example.people.visits

private const val OPTION: String = "--"
private const val USAGE: String = """usage: kortex-example operator <command> [options]

  prepare            writes keys and certificates once, before anything else starts
  guard              gives the control plane its rights on etcd and switches its authentication on
  apply              brings the fleets and the access policies of the configuration to the control plane
  tokens             keeps a fresh join token ready for every instance until it is stopped
  fleets             shows what is wanted and what runs
  instances          shows every instance
  drain <host>       lets an instance finish its calls and stop
  book <key> <cents> books a payment
  ask <question>     asks the model

  join <name>              signs a person up, or in again
  own <name>               makes them the owner of the tenant, who describes the customers
  trust <owner> <name>     makes a person a customer
  distrust <owner> <name>  takes that back
  pay <name> <key> <cents> pays as this person
"""

private val lone: Map<String, suspend (List<String>) -> RoleExit> = mapOf("prepare" to ::prepare, "guard" to ::guard)

private val meshed: Map<String, suspend (Mesh, List<String>) -> Unit> = mapOf(
    "apply" to { mesh, _ -> apply(mesh) },
    "fleets" to { mesh, _ -> fleets(mesh) },
    "instances" to { mesh, _ -> instances(mesh) },
    "drain" to ::drain,
    "book" to ::book,
    "ask" to ::ask,
)

internal suspend fun operator(arguments: List<String>, report: (RoleExit) -> Unit): RoleExit {
    val words = arguments.takeWhile { word -> !word.startsWith(OPTION) }
    val options = arguments.drop(words.size)
    val command = words.firstOrNull().orEmpty()
    if (command == "tokens") tokens(options, report)
    val alone = lone[command]?.let { run -> run(options) }
    val done = alone ?: meshed[command]?.let { work -> onMesh(options) { mesh -> work(mesh, words.drop(1)) } }
    val visited = done ?: command.takeIf(visits::containsKey)?.let { visit(it, words.drop(1), options) }
    return visited ?: RoleExit(code = LaunchExit.USAGE, errors = USAGE)
}
