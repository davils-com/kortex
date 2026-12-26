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

package com.davils.kortex.addon.redis.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kollect.core.health.HealthIndicator
import com.davils.konfetti.core.TopicKey
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.redis.RedisConfiguration
import com.davils.kortex.addon.redis.RedisEvent
import com.davils.kortex.addon.redis.RedisSession
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kredis.cache.Cache
import com.davils.kredis.cache.cache
import com.davils.kredis.core.Client
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.pubsub.PubSub
import com.davils.kredis.pubsub.pubSub
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class RedisRuntime(private val settings: RedisConfiguration, private val label: String) {
    private val opened: CompletableDeferred<OpenRedis> = CompletableDeferred()

    val health: HealthIndicator = HealthIndicator { opened.await().check() }

    val topic: TopicKey<RedisEvent> = RedisEvent.topicOf(label)

    val announced: HeldEvents<RedisEvent> = HeldEvents(topic)

    suspend fun open(context: AddonContext): RedisSession {
        val connector = Connector(settings = settings, label = label, context = context)
        val connection = connector.open()
        var isOpen = false
        try {
            val open = OpenRedis(
                session = sessionOf(connection, context),
                connection = connection,
                contexts = connector.contexts,
                settings = settings,
                label = label,
                context = context,
                announced = announced,
            )
            if (settings.isConnectedOnStart) reach(open)
            open.follow()
            isOpen = opened.complete(open)
            return open.session
        } finally {
            if (!isOpen) withContext(NonCancellable) { shut(connection, context) }
        }
    }

    suspend fun close(context: AddonContext) {
        val open = opened.await()
        val isDrained = open.close()
        val interrupted = RedisEvent.Interrupted(server = label, timeout = settings.drainTimeout)
        if (!isDrained) Emitter(context.events, topic).send(interrupted)
    }

    private suspend fun shut(connection: Connection, context: AddonContext) {
        withContext(context.dispatcher) { connection.close() }
    }

    private suspend fun reach(open: OpenRedis) {
        val outcome = open.reach()
        val failure = (outcome as? Outcome.Failure)?.failure ?: return
        throw StartRefusedException("Redis could not be reached: ${(failure as ClientFailure).message}")
    }

    private fun sessionOf(connection: Connection, context: AddonContext): RedisSession {
        val client = connection.client
        return RedisSession(
            commands = connection.commands,
            client = client,
            cluster = connection.cluster,
            sentinel = connection.sentinel,
            pubSub = client?.let { found -> subscribed(found, context) },
            caches = client?.let { found -> cachesOf(found, context) }.orEmpty(),
            patterns = Patterns(context),
        )
    }

    private fun subscribed(client: Client, context: AddonContext): PubSub? {
        if (!settings.isSubscribing) return null
        return pubSub(client, context.scope) {
            meters = context.meters
            events = context.events
            logger = context.logger
            failures = context.failures
            settings.steps.subscriptions.forEach { step -> step() }
        }
    }

    private fun cachesOf(client: Client, context: AddonContext): Map<String, Cache> =
        settings.steps.caches.mapValues { (name, steps) ->
            cache(client, context.scope) {
                this.name = name
                meters = context.meters
                timeSource = context.timeSource
                steps.forEach { step -> step() }
            }
        }
}
