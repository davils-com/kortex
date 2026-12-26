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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.pool.PoolBuilder
import com.davils.kostgres.core.tenancy.TenancyBuilder
import com.davils.kostgres.exposed.ExposedBuilder
import com.davils.kostgres.notification.NotifierBuilder

internal class PostgresSteps(
    databases: List<DatabaseBuilder.() -> Unit>,
    pools: List<PoolBuilder.() -> Unit>,
    tenancies: List<TenancyBuilder.() -> Unit>,
    notifiers: List<NotifierBuilder.() -> Unit>,
    queries: List<ExposedBuilder.() -> Unit>,
    val ownership: Ownership?,
) {
    val databases: List<DatabaseBuilder.() -> Unit> = databases.immutableList()

    val pools: List<PoolBuilder.() -> Unit> = pools.immutableList()

    val tenancies: List<TenancyBuilder.() -> Unit> = tenancies.immutableList()

    val notifiers: List<NotifierBuilder.() -> Unit> = notifiers.immutableList()

    val queries: List<ExposedBuilder.() -> Unit> = queries.immutableList()
}
