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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.redis.internal

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.redis.RedisCacheModel
import com.davils.kortex.addon.redis.ViolationCodes
import com.davils.kredis.core.Limits
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.sentinel.SentinelBuilder
import kotlin.reflect.KProperty
import kotlin.time.Duration

private const val MAX_USER_LENGTH: Int = 128
private val printable: CharRange = '!'..'~'
private val cacheNames: Regex = Regex("[a-z0-9][a-z0-9._-]{0,63}")

internal fun isCacheName(name: String): Boolean = cacheNames.matches(name)

internal fun ValidationScope.bounded(property: KProperty<*>, value: Int, range: IntRange) {
    if (value in range) return
    fail(property, "must be from ${range.first} to ${range.last}", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.atLeast(property: KProperty<*>, value: Long, minimum: Long) {
    if (value < minimum) fail(property, "must be at least $minimum", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.between(property: KProperty<*>, duration: Duration, range: ClosedRange<Duration>) {
    if (duration in range) return
    fail(property, "must be from ${range.start} to ${range.endInclusive}", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.positive(property: KProperty<*>, duration: Duration) {
    val isFitting = duration.isFinite() && duration.isPositive()
    if (!isFitting) fail(property, "must be positive and finite", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.user(property: KProperty<*>, name: String?) {
    val isSized = name == null || name.length in 1..MAX_USER_LENGTH
    val isFitting = isSized && name.orEmpty().all(printable::contains)
    if (!isFitting) fail(property, "must name a user in printable ASCII without spaces", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.client(property: KProperty<*>, name: String?) {
    val isSized = name == null || name.length in 1..Limits.MAX_CLIENT_NAME_LENGTH
    val isFitting = isSized && name.orEmpty().all(printable::contains)
    if (!isFitting) fail(property, "must be printable ASCII without spaces", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.master(property: KProperty<*>, name: String) {
    val isFitting = name.length in 1..SentinelBuilder.MAX_MASTER_LENGTH && name.all(printable::contains)
    if (!isFitting) fail(property, "must name the primary as the sentinels do", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.addresses(
    property: KProperty<*>,
    texts: List<String>,
    range: IntRange,
    port: Port = ServerAddress.DEFAULT_PORT,
) {
    val parsed = texts.mapNotNull { text -> addressOf(text, port) }
    val isDistinct = parsed.size == texts.size && parsed.distinct().size == texts.size
    if (!isDistinct) fail(property, "must name every server once as host or host:port", ViolationCodes.INVALID_HOST)
    if (texts.size !in range) {
        fail(property, "must name from ${range.first} to ${range.last} servers", ViolationCodes.INVALID_SIZE)
    }
}

internal fun ValidationScope.cache(property: KProperty<*>, name: String, part: RedisCacheModel) {
    if (!isCacheName(name)) fail(property, "must have names a key can start with", ViolationCodes.INVALID_NAME)
    checked(property, part)
}

internal fun ValidationScope.checked(property: KProperty<*>, part: Validatable) {
    within(property) {
        with(part) { validate() }
    }
}
