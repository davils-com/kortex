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

package com.davils.kortex.raft.fixture

import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.StateMachine
import kotlinx.io.bytestring.ByteString

private const val BROKE: String = "The machine broke"

internal class Broken : StateMachine {
    override suspend fun apply(index: LogIndex, command: ByteString): ByteString = error(BROKE)

    override suspend fun snapshot(): ByteString = error(BROKE)

    override suspend fun restore(snapshot: ByteString): Unit = error(BROKE)
}
