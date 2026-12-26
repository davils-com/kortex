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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.extension.Extensions
import com.davils.katalog.core.FileSystem
import com.davils.kollect.core.health.HealthIndicator
import com.davils.konfetti.core.TopicKey
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.postgres.PostgresConfiguration
import com.davils.kortex.addon.postgres.PostgresEvent
import com.davils.kortex.addon.postgres.PostgresSession
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.DeferredCoordination
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kostgres.outbox.Publisher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class PostgresRuntime(private val settings: PostgresConfiguration, private val label: String) {
    private val opened: CompletableDeferred<OpenPostgres> = CompletableDeferred()
    private val coordinating: CompletableDeferred<Coordination> = CompletableDeferred()

    val health: HealthIndicator = HealthIndicator { opened.await().check() }

    val coordination: Coordination? = settings.coordination?.let { DeferredCoordination(coordinating) }

    val topic: TopicKey<PostgresEvent> = PostgresEvent.topicOf(label)

    val announced: HeldEvents<PostgresEvent> = HeldEvents(topic)

    suspend fun open(context: AddonContext, files: FileSystem?): PostgresSession {
        val databases = Databases(settings = settings, label = label, context = context)
        val opening = Opening(
            settings = settings,
            databases = databases,
            context = context,
            files = files,
            announced = announced,
        )
        var open: OpenPostgres? = null
        try {
            open = opening.open()
        } finally {
            if (open == null) withContext(NonCancellable) { databases.shut() }
        }
        open.coordination?.let(coordinating::complete)
        open.reach(context.scope)
        open.rotate(context)
        opened.complete(open)
        return open.session
    }

    suspend fun relay(context: AddonContext, contributed: Extensions<Publisher>?) {
        val publishers = contributed?.contributed().orEmpty()
        val publisher = settings.outbox?.publisher ?: publishers.firstOrNull() ?: return
        val open = opened.await()
        open.relay(context.scope, publisher)
    }

    suspend fun close(context: AddonContext) {
        val open = opened.await()
        val isDrained = open.close(settings.drainTimeout)
        val interrupted = PostgresEvent.Interrupted(database = label, timeout = settings.drainTimeout)
        if (!isDrained) Emitter(context.events, topic).send(interrupted)
    }

    private fun Extensions<Publisher>.contributed(): List<Publisher> = values.value.map { found -> found.value }
}
