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

package com.davils.kortex.addon.postgres.internal

internal const val DEFAULT_PORT: Int = 5_432
internal const val MAX_PORT: Int = 65_535
internal const val MAX_THRESHOLD: Int = 1_000
internal const val MAX_CACHE: Int = 10_000
internal const val MAX_ATTEMPTS: Int = 10
internal const val PUBLIC: String = "public"
internal const val DEFAULT_HISTORY: String = "flyway_schema_history"
internal const val DEFAULT_BUFFER: Int = 256
internal const val MAX_BUFFER: Int = 65_536
internal const val DEFAULT_OUTBOX_SCHEMA: String = "kostgres_outbox"
internal const val DEFAULT_BATCH: Int = 100
internal const val MAX_BATCH: Int = 1_000
internal const val DEFAULT_ATTEMPTS: Int = 20
internal const val MAX_DELIVERIES: Int = 10_000
internal const val DEFAULT_EXPOSED_FETCH: Int = 1_000
