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

package com.davils.kortex.core.flags

/**
 * Where a flag is evaluated: the instance and version of the service, its place in the mesh and, optionally, the
 * subject of the evaluation.
 *
 * Immutable and thread-safe. Its [toString] never shows the subject.
 *
 * @property instance the instance of the service.
 * @property version the version of the service.
 * @property cell the cell of the instance, or `null` when it is not known.
 * @property region the region of the instance, or `null` when it is not known.
 * @property zone the zone of the instance, or `null` when it is not known.
 * @property subject what the evaluation is for, such as a user, or `null`.
 * @since 1.0.0
 */
public class FlagContext(
    public val instance: String,
    public val version: String,
    public val cell: String? = null,
    public val region: String? = null,
    public val zone: String? = null,
    public val subject: String? = null,
) {
    private val facts: List<Any?> get() = listOf(instance, version, cell, region, zone, subject)

    /**
     * Returns this context for [subject].
     *
     * @param subject what the evaluation is for.
     * @return the context.
     * @since 1.0.0
     */
    public fun about(subject: String): FlagContext = FlagContext(
        instance = instance,
        version = version,
        cell = cell,
        region = region,
        zone = zone,
        subject = subject,
    )

    override fun equals(other: Any?): Boolean = other is FlagContext && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "FlagContext($instance, version=$version, zone=${zone.orEmpty()})"
}
