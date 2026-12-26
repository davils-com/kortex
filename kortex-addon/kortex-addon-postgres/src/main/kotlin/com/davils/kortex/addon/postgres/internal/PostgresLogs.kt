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

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.addon.postgres.PostgresEvent

private const val DATABASE: String = "database"

internal fun Logger.log(event: PostgresEvent) {
    when (event) {
        is PostgresEvent.Migrated -> {
            info {
                field(name = DATABASE, value = event.database)
                field(name = "part", value = event.part)
                field(name = "applied", value = "${event.applied}")
                field(name = "version", value = event.version ?: "none")
                "The schema is at the version the service needs"
            }
        }

        is PostgresEvent.TlsRotated -> {
            info {
                field(name = DATABASE, value = event.database)
                field(name = "expiresAt", value = "${event.expiresAt ?: "none"}")
                "New certificates of the database are in use"
            }
        }

        is PostgresEvent.TlsRefused -> {
            warn {
                field(name = DATABASE, value = event.database)
                field(name = "reason", value = event.reason)
                "New certificates of the database were refused, the last good ones stay in use"
            }
        }

        is PostgresEvent.Interrupted -> {
            warn {
                field(name = DATABASE, value = event.database)
                field(name = "timeout", value = "${event.timeout}")
                "The database was closed while transactions still ran"
            }
        }
    }
}
