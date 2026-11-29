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

import com.davils.kore.core.random.Entropy
import com.davils.kortex.raft.internal.Driver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Describes a node of a Raft group; it runs once [RaftNode.start] is called.
 *
 * @param scope the scope every coroutine of the node runs in.
 * @param dispatcher the dispatcher it runs on.
 * @param entropy the secure randomness that spreads its elections and names its reads.
 * @param configure the description.
 * @return the node.
 * @throws com.davils.kore.core.validation.ValidationException when the description is invalid, with every problem.
 * @since 1.0.0
 */
public fun raftNode(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    entropy: Entropy,
    configure: RaftBuilder.() -> Unit,
): RaftNode {
    val builder = RaftBuilder()
    builder.configure()
    val configuration = builder.build()
    val driver = Driver(configuration = configuration, scope = scope, dispatcher = dispatcher, entropy = entropy)
    return RaftNode(configuration = configuration, driver = driver)
}
