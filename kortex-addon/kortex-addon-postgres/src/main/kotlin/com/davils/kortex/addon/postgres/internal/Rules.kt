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

package com.davils.kortex.addon.postgres.internal

import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.ViolationCodes
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.endpoint.Host
import com.davils.kostgres.core.name.Identifier
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MAX_DATABASE_LENGTH: Int = 63
private const val SETTING_PARTS: Int = 2
private const val IDENTIFIER_MESSAGE: String = "must be an identifier of at most ${Limits.MAX_IDENTIFIER_LENGTH} bytes"
private val databases: Regex = Regex("[A-Za-z0-9_.-]{1,$MAX_DATABASE_LENGTH}")
private val printable: CharRange = ' '..'~'

internal fun ValidationScope.bounded(property: KProperty<*>, value: Int, range: IntRange) {
    if (value in range) return
    fail(property, "must be from ${range.first} to ${range.last}", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.between(property: KProperty<*>, duration: Duration, range: ClosedRange<Duration>) {
    if (duration in range) return
    fail(property, "must be from ${range.start} to ${range.endInclusive}", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.atLeast(property: KProperty<*>, duration: Duration, minimum: Duration) {
    val isFitting = duration.isFinite() && duration >= minimum
    if (!isFitting) fail(property, "must be finite and at least $minimum", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.positive(property: KProperty<*>, duration: Duration) {
    val isFitting = duration.isFinite() && duration.isPositive()
    if (!isFitting) fail(property, "must be positive and finite", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.wholeSeconds(property: KProperty<*>, duration: Duration) {
    val isFitting = duration.isPositive() && duration == duration.inWholeSeconds.seconds
    if (!isFitting) fail(property, "must be whole seconds of at least one", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.shorter(
    property: KProperty<*>,
    duration: Duration,
    other: KProperty<*>,
    limit: Duration,
) {
    if (duration < limit) return
    fail(property, "must be shorter than ${other.name}", ViolationCodes.TIMEOUT_ORDER)
}

internal fun ValidationScope.notLonger(
    property: KProperty<*>,
    duration: Duration,
    other: KProperty<*>,
    limit: Duration,
) {
    if (duration <= limit) return
    fail(property, "must not be longer than ${other.name}", ViolationCodes.TIMEOUT_ORDER)
}

internal fun ValidationScope.identifier(property: KProperty<*>, name: String?) {
    val isFitting = name == null || Identifier.parseOrNull(name) != null
    if (!isFitting) fail(property, IDENTIFIER_MESSAGE, ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.identifiers(property: KProperty<*>, names: List<String>) {
    val isFitting = names.all { name -> Identifier.parseOrNull(name) != null }
    if (!isFitting) fail(property, IDENTIFIER_MESSAGE, ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.role(property: KProperty<*>, name: String) {
    val isFitting = name.length in 1..Limits.MAX_IDENTIFIER_LENGTH && name.all(printable::contains)
    if (!isFitting) fail(property, "must name a role", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.application(property: KProperty<*>, name: String) {
    val isShaped = name.length in 1..Limits.MAX_APPLICATION_NAME_LENGTH && !name.startsWith(' ')
    val isFitting = isShaped && name.all(printable::contains)
    if (!isFitting) fail(property, "must name the application in printable ASCII", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.database(property: KProperty<*>, name: String) {
    if (databases.matches(name)) return
    fail(property, "must name the database with letters, digits, _, . and -", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.host(property: KProperty<*>, name: String) {
    if (Host.parseOrNull(name) != null) return
    fail(property, "must be a host name or an address", ViolationCodes.INVALID_HOST)
}

internal fun ValidationScope.servers(property: KProperty<*>, hosts: List<String>, most: Int) {
    val parsed = hosts.mapNotNull(Host::parseOrNull)
    val authorities = parsed.map { host -> host.authority }
    val isFitting = parsed.size == hosts.size && authorities.distinct().size == hosts.size && hosts.size <= most
    if (!isFitting) fail(property, "must name every host once, at most $most", ViolationCodes.INVALID_HOST)
}

internal fun ValidationScope.setting(property: KProperty<*>, name: String) {
    val parts = name.split('.')
    val isFitting = parts.size == SETTING_PARTS && parts.all { part -> Identifier.parseOrNull(part) != null }
    if (!isFitting) fail(property, "must be two identifiers separated by a dot", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.schemaPrefix(property: KProperty<*>, prefix: String) {
    val isIdentifier = prefix.isEmpty() || Identifier.parseOrNull(prefix) != null
    val isFitting = isIdentifier && !prefix.startsWith("pg_")
    if (!isFitting) fail(property, "must be empty or start an identifier outside pg_", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.mount(property: KProperty<*>, name: String?) {
    val isFitting = name == null || Scheme.isValid(name)
    if (!isFitting) fail(property, "must be the name of a mount", ViolationCodes.INVALID_MOUNT)
}

internal fun ValidationScope.directory(property: KProperty<*>, name: String) {
    val isInside = !name.startsWith('/') && name.split('/').none { segment -> segment == ".." }
    val isFitting = isInside && isolated { Path.parse("mount://$name") }.isSuccess
    if (!isFitting) fail(property, "must be a path below the mount", ViolationCodes.INVALID_MOUNT)
}

internal fun ValidationScope.checked(property: KProperty<*>, part: Validatable) {
    within(property) {
        with(part) { validate() }
    }
}
