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

import com.davils.katalog.files.write
import com.davils.kortex.example.RoleExit
import com.davils.kortex.network.api.authority.client.AuthorityTokensClient
import com.davils.kortex.network.api.authority.model.AuthorityJoinTokenRequest
import com.davils.kortex.network.api.authority.operation.AuthorityCreateJoinTokenResult
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val interval: Duration = 30.seconds
private val hurry: Duration = 1.seconds
private val lifetime: Duration = 5.minutes

internal suspend fun tokens(options: List<String>, report: (RoleExit) -> Unit): Nothing {
    while (true) {
        val exit = onMesh(options, work = ::issue)
        report(exit)
        delay(interval.takeIf { exit.code == 0 } ?: hurry)
    }
}

internal suspend fun issue(mesh: Mesh) {
    val root = mesh.disk.directory(mesh.plan.material)
    val authority = AuthorityTokensClient(mesh.controlPlane)
    mesh.plan.fleets.forEach { (service, fleet) ->
        val request = AuthorityJoinTokenRequest(service = service, ttlSeconds = lifetime.inWholeSeconds.toInt())
        fleet.instances.forEach { instance ->
            val created = authority.createJoinToken(request)
            val token = (created as? AuthorityCreateJoinTokenResult.Ok)?.run { body.token }
            token?.let { text -> root.file("$instance/token").write(text) { ownerOnly() } }
            token ?: mesh.notes.refuse("token of $instance: ${created.javaClass.simpleName}")
        }
    }
}
