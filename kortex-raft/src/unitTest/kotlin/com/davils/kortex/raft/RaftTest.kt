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

package com.davils.kortex.raft

import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.raft.fixture.Recording
import com.davils.kortex.raft.fixture.unreadableStorage
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import kotlinx.coroutines.flow.first

private const val SPEC_TIMEOUT: Long = 60_000L

private fun machineOf(name: String) = createPlugin(name = name) {
    contribute(RaftMachines, Recording())
    start { name }
}

class RaftTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the plugin") {
        test("takes the state machine another plugin hands it, but only one and never beside one of its own") {
            withTestService(configure = {
                install(Raft) {
                    node {
                        id = NodeId(1L)
                        members = Membership(setOf(NodeId(1L)))
                    }
                }
                install(machineOf("machine"))
            }) { tested -> checkNotNull(tested.plugin(Raft)).status.first { status -> status.role == Role.Leader } }
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(Raft) {
                        node {
                            id = NodeId(1L)
                            members = Membership(setOf(NodeId(1L)))
                        }
                    }
                    install(machineOf("first"))
                    install(machineOf("second"))
                }) { }
            }
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(Raft) {
                        node {
                            id = NodeId(1L)
                            machine = Recording()
                        }
                    }
                    install(machineOf("machine"))
                }) { }
            }
        }

        test("fails the start of its service when its member cannot start") {
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(Raft) {
                        node {
                            id = NodeId(1L)
                            machine = Recording()
                            storage = unreadableStorage()
                        }
                    }
                }) { }
            }
        }
    }
})
