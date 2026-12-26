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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.outbox.OutboxBuilder
import com.davils.kostgres.outbox.Publisher

/**
 * The validated description of the outbox of [Postgres].
 *
 * Immutable and thread-safe.
 *
 * @property publisher what publishes the messages, or `null` when another addon contributes it.
 * @since 1.0.0
 */
public class PostgresOutboxConfiguration internal constructor(
    public val publisher: Publisher?,
    steps: List<OutboxBuilder.() -> Unit>,
) : Validatable {
    internal val steps: List<OutboxBuilder.() -> Unit> = steps.immutableList()

    override fun ValidationScope.validate(): Unit = Unit

    override fun toString(): String = "PostgresOutboxConfiguration(hasPublisher=${publisher != null})"
}
