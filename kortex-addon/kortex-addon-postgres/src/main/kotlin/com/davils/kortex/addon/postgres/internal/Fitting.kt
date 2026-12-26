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

import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.addon.postgres.PostgresModel
import com.davils.kortex.addon.postgres.ViolationCodes
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.tls.ChannelBinding

internal fun ValidationScope.fitting(model: PostgresModel) {
    val connection = model.connection
    val isEnding = model.transactions.statementTimeout < connection.socketTimeout
    if (!isEnding) {
        fail(model::transactions, "must end a statement before connection.socketTimeout", ViolationCodes.TIMEOUT_ORDER)
    }
    val isUnverifiable = !model.isPlaintext && model.tls.anchors.isEmpty()
    if (isUnverifiable) fail(model::tls, "must name the anchors that vouch for the server", ViolationCodes.TLS_MISMATCH)
    val isBoundWithoutTls = model.isPlaintext && model.handshake.channelBinding == ChannelBinding.Require
    if (isBoundWithoutTls) fail(model::handshake, "needs TLS to bind the login to", ViolationCodes.TLS_MISMATCH)
    if (model.profile == Profile.TransactionPooler) pooled(model)
}

private fun ValidationScope.pooled(model: PostgresModel) {
    val preparing = model.connection.prepareThreshold ?: 0
    val conflicts = listOfNotNull(
        (model::connection to "cannot prepare statements").takeIf { preparing != 0 },
        (model::endpoint to "cannot set a schema").takeIf { model.endpoint.schema != null },
        (model::notifications to "cannot listen").takeIf { model.notifications.isEnabled },
        (model::migrations to "cannot migrate").takeIf { model.migrations.mode != MigrationMode.Off },
    )
    conflicts.forEach { (property, reason) ->
        fail(property, "$reason behind a pooler in transaction mode", ViolationCodes.PROFILE_CONFLICT)
    }
}
