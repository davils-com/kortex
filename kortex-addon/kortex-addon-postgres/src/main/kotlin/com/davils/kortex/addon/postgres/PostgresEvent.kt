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

package com.davils.kortex.addon.postgres

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kore.core.annotation.DavilsInternal
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * What the addon [Postgres] did with a database, published on [TOPIC] of the event bus of the service; what happens to
 * its connections is a `DatabaseEvent` of kostgres. No event holds a secret or a value of a row.
 *
 * @since 1.0.0
 */
public sealed interface PostgresEvent : Event {
    /**
     * The name of the database in the telemetry, such as `postgres`.
     *
     * @since 1.0.0
     */
    public val database: String

    /**
     * The schema of a part is at the version the service needs.
     *
     * @property database the name of the database in the telemetry.
     * @property part what was migrated: `application`, `outbox` or `coordination`.
     * @property applied how many migrations ran.
     * @property version the version of the schema, or `null` when no migration ever ran.
     * @since 1.0.0
     */
    public class Migrated internal constructor(
        override val database: String,
        public val part: String,
        public val applied: Int,
        public val version: String?,
    ) : PostgresEvent {
        override fun toString(): String =
            "Migrated($database, part=$part, applied=$applied, version=${version ?: "none"})"
    }

    /**
     * New certificates are in use.
     *
     * @property database the name of the database in the telemetry.
     * @property expiresAt when the first certificate of the identity expires, or `null` without an identity.
     * @since 1.0.0
     */
    public class TlsRotated internal constructor(override val database: String, public val expiresAt: Instant?) :
        PostgresEvent {
        override fun toString(): String = "TlsRotated($database, expiresAt=${expiresAt ?: "none"})"
    }

    /**
     * New certificates were refused, the last good ones stay in use.
     *
     * @property database the name of the database in the telemetry.
     * @property reason why, without the content of a file.
     * @since 1.0.0
     */
    public class TlsRefused internal constructor(override val database: String, public val reason: String) :
        PostgresEvent {
        override fun toString(): String = "TlsRefused($database, reason=$reason)"
    }

    /**
     * The database was closed while transactions still ran, which were ended.
     *
     * @property database the name of the database in the telemetry.
     * @property timeout how long the addon waited for them.
     * @since 1.0.0
     */
    public class Interrupted internal constructor(override val database: String, public val timeout: Duration) :
        PostgresEvent {
        override fun toString(): String = "Interrupted($database, timeout=$timeout)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val LABEL: String = "postgres"

        /**
         * The topic the addon publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<PostgresEvent> = topicOf(LABEL)

        /**
         * The topic of the database [name] of the service, which the addon of [postgres] publishes on.
         *
         * @param name the name of the database, as [postgres] takes it.
         * @return the topic.
         * @throws IllegalArgumentException if [name] breaks the rule of [postgres].
         * @since 1.0.0
         */
        public fun topic(name: String): TopicKey<PostgresEvent> {
            require(isDatabaseName(name)) { "The name is a lower-case letter, then letters, digits and hyphens" }
            return topicOf("$LABEL-$name")
        }

        internal fun topicOf(label: String): TopicKey<PostgresEvent> =
            TopicKey("kortex." + label.replaceFirst(oldChar = '-', newChar = '.'))
    }
}
