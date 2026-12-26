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

package com.davils.kortex.addon.job.internal

import com.davils.kontinuity.core.InstanceName
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.job.Exclusivity
import com.davils.kortex.addon.job.JobStatus
import com.davils.kortex.addon.job.JobTuningModel
import com.davils.kortex.addon.job.Limits
import com.davils.kortex.addon.job.ViolationCodes
import com.davils.kortex.core.coordination.CoordinationNames
import com.davils.kron.core.JobId
import com.davils.kron.core.JobState
import com.davils.kron.core.cron.CronExpression
import com.davils.kron.core.cron.CronParsing
import com.davils.kron.core.trigger.Trigger
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlin.reflect.KProperty
import kotlin.time.Duration

private const val LATEST: String = "9999999999999"
private val names: Regex = Regex("[a-z][a-z0-9-]{0,62}")
private val indicators: Regex = Regex("[a-z][a-z0-9_]{0,62}")

internal fun cronOf(text: String): CronExpression? = (CronExpression.parse(text) as? CronParsing.Parsed)?.expression

internal fun statusOf(state: JobState): JobStatus = when (state) {
    is JobState.Waiting -> JobStatus.Waiting(state.next)
    JobState.Running -> JobStatus.Running
    JobState.Paused -> JobStatus.Paused
    JobState.Completed, JobState.Cancelled -> JobStatus.Completed
}

internal fun zoneOf(name: String): TimeZone? = TimeZoneContext.System.getOrNull(name)

internal fun instanceNameOf(id: JobId): String = "jobs.$id"

internal fun claimKeyOf(id: JobId, moment: String): String = "$id.$moment"

internal fun ValidationScope.bounded(property: KProperty<*>, value: Int, range: IntRange) {
    if (value in range) return
    fail(property, "must be from ${range.first} to ${range.last}", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.between(property: KProperty<*>, duration: Duration, range: ClosedRange<Duration>) {
    if (duration in range) return
    fail(property, "must be from ${range.start} to ${range.endInclusive}", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.cron(property: KProperty<*>, text: String?) {
    val parsing = text?.let(CronExpression::parse) as? CronParsing.Invalid ?: return
    fail(property, "is no cron expression: ${parsing.reason}", ViolationCodes.INVALID_CRON)
}

internal fun ValidationScope.zone(property: KProperty<*>, name: String) {
    if (zoneOf(name) == null) fail(property, "must name a time zone of the IANA", ViolationCodes.INVALID_ZONE)
}

internal fun ValidationScope.lease(property: KProperty<*>, name: String) {
    if (CoordinationNames.isLease(name)) return
    fail(property, "must be lower-case letters, digits, dots and hyphens", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.directory(property: KProperty<*>, name: String) {
    if (names.matches(name)) return
    fail(property, "must be a lower-case letter, then letters, digits and hyphens", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.indicator(property: KProperty<*>, name: String) {
    if (indicators.matches(name)) return
    fail(property, "must be a lower-case letter, then letters, digits and _", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.mount(property: KProperty<*>, name: String?, exclusivity: Exclusivity) {
    val isNeeded = exclusivity == Exclusivity.Files
    if (isNeeded != (name != null)) {
        fail(property, "belongs to the exclusivity Files, which needs it", ViolationCodes.MOUNT_MISMATCH)
    }
    val isNamed = name == null || names.matches(name)
    if (!isNamed) fail(property, "must name a mount of the file system", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.interval(property: KProperty<*>, trigger: Trigger) {
    val every = trigger as? Trigger.Every ?: return
    val isTooShort = every.interval < Limits.MIN_INTERVAL
    if (isTooShort) fail(property, "must leave ${Limits.MIN_INTERVAL} between runs", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.exclusive(property: KProperty<*>, id: JobId, isExclusive: Boolean) {
    val isNamed = InstanceName.isValid(instanceNameOf(id))
    val isClaimable = !isExclusive || CoordinationNames.isKey(claimKeyOf(id, LATEST))
    val message = "must be words of lower-case letters and digits, joined by a dot or a hyphen, and at most 114 long"
    if (!isNamed || !isClaimable) fail(property, message, ViolationCodes.INVALID_ID)
}

internal fun ValidationScope.tuned(property: KProperty<*>, name: String, part: JobTuningModel) {
    if (!JobId.isValid(name)) fail(property, "must be named by the ids of jobs", ViolationCodes.INVALID_ID)
    within(property) { with(part) { validate() } }
}
