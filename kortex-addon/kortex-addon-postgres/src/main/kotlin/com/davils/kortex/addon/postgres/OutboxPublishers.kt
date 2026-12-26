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

import com.davils.kaddon.core.extension.Cardinality
import com.davils.kaddon.core.extension.ExtensionPoint
import com.davils.kaddon.core.extension.extensionPoint
import com.davils.kostgres.outbox.Publisher

/**
 * The extension point through which another addon publishes the messages of the outbox of [Postgres], such as to a
 * broker; it takes one. The relay starts once every addon of the service started, so that a publisher may use what its
 * addon opens when it starts. A [PostgresOutboxBuilder.publisher] of the application wins, and a further database of
 * [postgres] takes its publisher from there only.
 *
 * @since 1.0.0
 */
public val OutboxPublishers: ExtensionPoint<Publisher> = extensionPoint(name = "kortex.postgres.publishers") {
    cardinality = Cardinality.Single
}
