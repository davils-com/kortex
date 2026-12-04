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

import com.davils.kore.core.annotation.DavilsInternal

/**
 * One rule of a [FlagDefinition]: the value of the flag for the evaluations whose version, cell, region and zone are
 * among those the rule names, where an empty set names every one, and whose bucket falls into its share.
 *
 * Immutable and thread-safe. Its [toString] never shows the value.
 *
 * @property value the value of the flag, read by the kind of the flag.
 * @property versions the versions the rule applies to.
 * @property cells the cells the rule applies to.
 * @property regions the regions the rule applies to.
 * @property zones the zones the rule applies to.
 * @property basisPoints the share of the buckets the rule applies to, from 0 to [FULL] basis points.
 * @property bucket what the share is drawn by.
 * @since 1.0.0
 */
public class FlagRule(
    public val value: String,
    public val versions: Set<String> = emptySet(),
    public val cells: Set<String> = emptySet(),
    public val regions: Set<String> = emptySet(),
    public val zones: Set<String> = emptySet(),
    public val basisPoints: Int = FULL,
    public val bucket: FlagBucket = FlagBucket.Instance,
) {
    private val facts: List<Any> get() = listOf(value, versions, cells, regions, zones, basisPoints, bucket)

    internal fun matches(context: FlagContext, salt: String): Boolean {
        val isPlaced = isIn(versions, context.version) &&
            isIn(cells, context.cell) &&
            isIn(regions, context.region) &&
            isIn(zones, context.zone)
        return isPlaced && isDrawn(context, salt)
    }

    private fun isIn(names: Set<String>, name: String?): Boolean = names.isEmpty() || name in names

    @OptIn(DavilsInternal::class)
    private fun isDrawn(context: FlagContext, salt: String): Boolean {
        val key = when (bucket) {
            FlagBucket.Instance -> context.instance
            FlagBucket.Subject -> context.subject
        }
        val drawn = key?.let { found -> bucketOf(salt = salt, key = found) } ?: FULL
        return drawn < basisPoints
    }

    override fun equals(other: Any?): Boolean = other is FlagRule && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "FlagRule(basisPoints=$basisPoints, bucket=$bucket)"

    /**
     * The limits of a rule.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Every bucket, ten thousand basis points.
         *
         * @since 1.0.0
         */
        public const val FULL: Int = 10_000
    }
}
