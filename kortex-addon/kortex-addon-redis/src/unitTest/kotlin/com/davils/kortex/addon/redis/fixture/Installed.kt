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

import com.davils.kaddon.core.HostBuilder
import com.davils.kortex.addon.redis.Redis
import com.davils.kortex.addon.redis.RedisBuilder
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki

internal const val ANCHOR: String = "ca.crt"
internal const val SERVICE: String = "service"
internal const val PHRASE: String = "phrase-for-tests"

internal fun HostBuilder.installed(prepared: Configured<RedisBuilder>) {
    install(Redis) { prepared.applyTo(this) }
}

internal suspend fun testMaterials(): Materials {
    val stored = MemoryMaterials()
    stored.anchor(ANCHOR, TestPki.create().anchor)
    stored.secret(name = SERVICE, text = PHRASE)
    return stored.materials()
}
