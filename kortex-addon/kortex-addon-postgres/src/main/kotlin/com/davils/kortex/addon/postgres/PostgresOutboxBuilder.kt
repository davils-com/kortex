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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kostgres.outbox.OutboxBuilder
import com.davils.kostgres.outbox.Publisher

/**
 * Describes the transactional outbox of the database.
 *
 * Not thread-safe: a description is written in one place.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class PostgresOutboxBuilder internal constructor() : ValidatingBuilder<PostgresOutboxConfiguration>() {
    private val steps: MutableList<OutboxBuilder.() -> Unit> = mutableListOf()

    override val subject: String get() = "outbox"

    /**
     * What publishes the messages of the outbox, at least once and in the order of their key; `null`, the default, when
     * another addon contributes it through [OutboxPublishers] or another service relays them.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var publisher: Publisher? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes the tables and the relay, such as the lease of a batch and the attempts of a message.
     *
     * @param block the description, as kostgres takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun settings(block: OutboxBuilder.() -> Unit) {
        checkOpen()
        steps += block
    }

    override fun assemble(): PostgresOutboxConfiguration =
        PostgresOutboxConfiguration(publisher = publisher, steps = steps)
}
