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

import com.davils.kortex.core.launch.LaunchExit
import com.davils.kortex.example.agent.agent
import com.davils.kortex.example.ai.aiRole
import com.davils.kortex.example.auth.authRole
import com.davils.kortex.example.controlplane.controlPlane
import com.davils.kortex.example.operator.operator
import com.davils.kortex.example.payment.paymentRole

private const val USAGE: String = """usage: kortex-example <role> [options]

  control-plane      looks after the life of the mesh, on etcd
  ai                 assesses payments and answers questions
  payment            books payments, for other services and for people
  auth               knows the people, how they sign in and what they may do
  operator <command> prepare, guard, apply, tokens, fleets, instances, drain, book, ask, join, own, trust,
                     distrust or pay

Every role takes the options of a launch; <role> --help shows them.
"""

private val roles: Map<String, suspend (List<String>, (RoleExit) -> Unit) -> RoleExit> = mapOf(
    "control-plane" to { arguments, _ -> controlPlane(arguments) },
    "ai" to { arguments, _ -> agent(aiRole(), arguments) },
    "payment" to { arguments, _ -> agent(paymentRole(), arguments) },
    "auth" to { arguments, _ -> agent(authRole(), arguments) },
    "operator" to ::operator,
)

internal suspend fun run(arguments: List<String>, report: (RoleExit) -> Unit): RoleExit {
    val role = roles[arguments.firstOrNull()] ?: return RoleExit(code = LaunchExit.USAGE, errors = USAGE)
    return role(arguments.drop(1), report)
}
