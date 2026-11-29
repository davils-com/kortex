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
import kotlinx.io.bytestring.encodeToByteString

internal class Recording : StateMachine {
    val applied: MutableList<String> = mutableListOf()

    var restores: Int = 0

    override suspend fun apply(index: LogIndex, command: ByteString): ByteString {
        val text = command.toByteArray().decodeToString()
        applied += text
        return "ok:$text".encodeToByteString()
    }

    override suspend fun snapshot(): ByteString = applied.joinToString(SEPARATOR).encodeToByteString()

    override suspend fun restore(snapshot: ByteString) {
        restores += 1
        applied.clear()
        val text = snapshot.toByteArray().decodeToString()
        applied += text.split(SEPARATOR).filter(String::isNotEmpty)
    }

    private companion object {
        private const val SEPARATOR: String = ","
    }
}
