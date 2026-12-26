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

import com.davils.kortex.addon.postgres.PostgresBuilder
import com.davils.kortex.addon.postgres.PostgresCoordinationModel
import com.davils.kortex.addon.postgres.PostgresExposedModel
import com.davils.kortex.addon.postgres.PostgresMigrationModel
import com.davils.kortex.addon.postgres.PostgresNotificationModel
import com.davils.kortex.addon.postgres.PostgresOutboxModel
import com.davils.kostgres.core.name.Identifier

internal fun PostgresBuilder.migrated(model: PostgresMigrationModel) {
    migrations {
        mode = model.mode
        mount = model.mount
        directory = model.directory
        migrator {
            table = Identifier(model.table)
            schema = model.schema?.let(::Identifier)
            isSchemaCreated = model.isSchemaCreated
            statementTimeout = model.statementTimeout
            lockTimeout = model.lockTimeout
        }
    }
}

internal fun PostgresBuilder.notified(model: PostgresNotificationModel) {
    notifications {
        bufferCapacity = model.bufferCapacity
        pollInterval = model.pollInterval
        retry = model.retry
        maxRetry = model.maxRetry
    }
}

internal fun PostgresBuilder.relayed(model: PostgresOutboxModel) {
    outbox {
        settings {
            schema = Identifier(model.schema)
            batchSize = model.batchSize
            pollInterval = model.pollInterval
            lease = model.lease
            publishTimeout = model.publishTimeout
            maxAttempts = model.maxAttempts
            retry = model.retry
            maxRetry = model.maxRetry
        }
    }
}

internal fun PostgresBuilder.queried(model: PostgresExposedModel) {
    exposed {
        fetchSize = model.fetchSize
        streamBuffer = model.streamBuffer
    }
}

internal fun PostgresBuilder.coordinated(model: PostgresCoordinationModel) {
    coordination {
        schema = model.schema
        isAsynchronousAllowed = model.isAsynchronousAllowed
    }
}
