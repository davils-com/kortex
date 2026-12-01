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

package com.davils.kortex.fixture.configuration

import com.davils.kaml.serialization.YamlFormat
import com.davils.kaml.serialization.yamlFormat
import kotlinx.serialization.KSerializer

private val sparse: YamlFormat = yamlFormat { isDefaultEncoded = false }

private val complete: YamlFormat = yamlFormat { isDefaultEncoded = true }

public fun <T> checkRoundTrips(serializer: KSerializer<T>, empty: T, full: T) {
    val written = sparse.encodeToString(serializer, empty)
    check(written.trim() == "{}") { "The empty value writes more than nothing: $written" }
    check(sparse.decodeFromString(serializer, written) == empty) { "The empty value does not read back" }
    listOf(sparse, complete).forEach { format ->
        val text = format.encodeToString(serializer, full)
        check(format.decodeFromString(serializer, text) == full) { "The full value does not read back: $text" }
    }
    val completed = complete.encodeToString(serializer, empty)
    check(complete.decodeFromString(serializer, completed) == empty) { "The defaults do not read back: $completed" }
}
