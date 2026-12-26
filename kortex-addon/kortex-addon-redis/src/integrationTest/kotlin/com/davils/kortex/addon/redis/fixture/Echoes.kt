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

package com.davils.kortex.addon.redis.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.commands.Strings
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value

internal suspend fun Commands.echoed(key: String): String? {
    val name = Key.of(key)
    val written = execute(Strings.set(name, Value.of("value of $key")))
    val read = execute(Strings.get(name)).takeIf { written.getOrNull() == true }
    return read?.getOrNull()?.toText()
}

private fun Value.toText(): String = bytes.toByteArray().decodeToString()
