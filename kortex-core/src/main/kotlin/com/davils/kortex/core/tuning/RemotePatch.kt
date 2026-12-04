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

package com.davils.kortex.core.tuning

import kotlinx.serialization.json.JsonObject

/**
 * A merge patch of one section of the configuration of a service, as RFC 7396 defines it, from a source outside the
 * process such as the control plane.
 *
 * Immutable and thread-safe. Its [toString] names the source and the revision only, never a value of the patch.
 *
 * @property patch the members of the patch; a `null` member removes a value, so that the default applies.
 * @property source where the patch comes from, such as the name of a config of the control plane.
 * @property revision the revision of the patch at its source.
 * @since 1.0.0
 */
public class RemotePatch(public val patch: JsonObject, public val source: String, public val revision: Long) {
    private val facts: List<Any> get() = listOf(patch, source, revision)

    override fun equals(other: Any?): Boolean = other is RemotePatch && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "RemotePatch($source@$revision)"
}
