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

package com.davils.kortex.fixture.raft

import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val SEPARATOR: String = "|"
private const val PAIRS: String = "\n"

public class KvMachine {
    private val values: MutableMap<String, String> = sortedMapOf()

    public fun valueOf(key: String): String? = values[key]

    public fun apply(command: ByteString) {
        val text = command.toByteArray().decodeToString()
        val (key, value) = text.split(SEPARATOR)
        values[key] = value
    }

    public fun snapshot(): ByteString {
        val text = values.entries.joinToString(PAIRS) { (key, value) -> key + SEPARATOR + value }
        return text.encodeToByteString()
    }

    public fun restore(data: ByteString) {
        values.clear()
        val text = data.toByteArray().decodeToString()
        val pairs = text.split(PAIRS).filter(String::isNotEmpty)
        pairs.forEach { pair ->
            val (key, value) = pair.split(SEPARATOR)
            values[key] = value
        }
    }

    public companion object {
        public fun commandOf(key: String, value: String): ByteString = (key + SEPARATOR + value).encodeToByteString()
    }
}
