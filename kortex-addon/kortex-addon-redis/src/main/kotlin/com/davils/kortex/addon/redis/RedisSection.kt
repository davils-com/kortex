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

package com.davils.kortex.addon.redis

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kortex.addon.redis.internal.described
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "redis"

/**
 * The section `redis` of the configuration of a service, which configures [Redis] from a [RedisModel].
 *
 * ```kotlin
 * install(Redis, settings[RedisSection])
 * ```
 *
 * The preparation builds the TLS context of a client from the key material of the section, without the trust store of
 * the JDK, and reads a password from a file once to report a broken one before the start. The file and the
 * certificates are read again while the service runs. What the caller of `install` adds joins the section; a block of
 * `client { }` that both declare is refused.
 *
 * @since 1.0.0
 */
public val RedisSection: Section<RedisModel, RedisBuilder> = sectionOf(SECTION)

/**
 * Returns the section of the addon [redis] with the same name.
 *
 * @param name the name of the Redis, as [redis] takes it.
 * @return the section `redis-<name>`.
 * @throws IllegalArgumentException if [name] breaks its rule.
 * @since 1.0.0
 */
public fun redisSection(name: String): Section<RedisModel, RedisBuilder> {
    require(isRedisName(name)) { "The name of a Redis is a lower-case letter, then letters, digits and hyphens" }
    return sectionOf("$SECTION-$name")
}

private fun sectionOf(id: String): Section<RedisModel, RedisBuilder> = section(
    definition = configuration<RedisModel>(id) { validated() },
    isPlaintext = RedisModel::isPlaintext,
) { model -> described(model) }
