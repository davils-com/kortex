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
import com.davils.kaddon.core.addon.Addon
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.redis.Redis
import com.davils.kortex.addon.redis.RedisBuilder
import com.davils.kortex.addon.redis.RedisCacheModel
import com.davils.kortex.addon.redis.RedisConfiguration
import com.davils.kortex.addon.redis.RedisCredentialsModel
import com.davils.kortex.addon.redis.RedisModel
import com.davils.kortex.addon.redis.RedisPubSubModel
import com.davils.kortex.addon.redis.RedisSection
import com.davils.kortex.addon.redis.RedisSession
import com.davils.kortex.addon.redis.RedisTopology
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.server.RedisServer
import com.davils.kredis.core.endpoint.AddressMapBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val HERE: String = "localhost"

internal class TestRedis(val server: RedisServer) {
    val materials: MemoryMaterials = MemoryMaterials()
    val login: RedisCredentialsModel = RedisCredentialsModel(user = RedisServer.USER, passwordFile = SERVICE)
    val tls: TlsMaterial = TlsMaterial(anchorNames = listOf(ANCHOR))

    init {
        materials.anchor(ANCHOR, server.pki.anchor)
        materials.secret(name = SERVICE, text = RedisServer.PHRASE)
    }

    fun model(
        topology: RedisTopology = RedisTopology.Single,
        at: Int = server.port,
        rotationInterval: Duration = 1.minutes,
        isWhole: Boolean = false,
    ): RedisModel = RedisModel(
        topology = topology,
        addressNames = listOf("$HERE:$at"),
        credentials = login,
        sentinelCredentials = login.takeIf { topology == RedisTopology.Sentinel },
        tls = tls,
        pubSub = RedisPubSubModel(isEnabled = isWhole),
        describedCaches = mapOf(CACHE to RedisCacheModel(isNear = true)).filter { isWhole },
        rotationInterval = rotationInterval,
    )

    suspend fun prepared(model: RedisModel): Configured<RedisBuilder> =
        when (val outcome = RedisSection.prepare(model, materials.materials())) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> error("The section was refused: ${outcome.failure}")
        }

    fun install(
        host: HostBuilder,
        prepared: Configured<RedisBuilder>,
        addon: Addon<RedisBuilder, RedisConfiguration, RedisSession> = Redis,
        configure: RedisBuilder.() -> Unit = {},
    ) {
        host.install(addon) {
            prepared.applyTo(this)
            configure()
        }
    }

    fun mapping(builder: AddressMapBuilder) {
        server.ports.forEach { inner ->
            val origin = builder.from("127.0.0.1", Port(inner))
            origin.to(HERE, Port(server.mapped(inner)))
        }
    }

    companion object {
        const val ANCHOR: String = "redis/ca.crt"
        const val SERVICE: String = "redis/service"
        const val CACHE: String = "products"
    }
}
