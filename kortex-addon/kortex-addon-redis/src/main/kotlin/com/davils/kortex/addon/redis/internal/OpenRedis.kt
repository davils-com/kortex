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
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.redis.RedisConfiguration
import com.davils.kortex.addon.redis.RedisEvent
import com.davils.kortex.addon.redis.RedisSession
import com.davils.kortex.core.configuration.RotationResult
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kredis.pubsub.PubSubState
import com.davils.krypt.tls.TlsContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val REACH_INTERVAL: Duration = 1.seconds

internal class OpenRedis(
    val session: RedisSession,
    private val connection: Connection,
    private val contexts: Set<TlsContext>,
    private val settings: RedisConfiguration,
    private val label: String,
    private val context: AddonContext,
    private val announced: HeldEvents<RedisEvent>,
) {
    private val reached: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private val refused: MutableStateFlow<Set<TlsContext>> = MutableStateFlow(emptySet())

    suspend fun check(): Health {
        val found = connection.indicator.check()
        val isBroken = found.status != HealthStatus.Up
        val troubles = listOf(
            refused.value.isNotEmpty(),
            listOfNotNull(session.pubSub).any { pubSub -> pubSub.state.value == PubSubState.Reconnecting },
        )
        val troubled = Health.degraded(ReasonCode.StateMatched).takeIf { true in troubles }
        val awaited = Health.down(ReasonCode.CheckFailed).takeUnless { reached.value }
        return awaited ?: found.takeIf { isBroken } ?: troubled ?: Health.Up
    }

    suspend fun reach(): Outcome<*, *> {
        val outcome = connection.reached()
        val isFirst = outcome is Outcome.Success && reached.compareAndSet(expect = false, update = true)
        if (isFirst) announced.send(RedisEvent.Reached(server = label, topology = settings.topology))
        return outcome
    }

    fun follow() {
        val _ = context.scope.launch {
            while (!reached.value) {
                if (reach() is Outcome.Failure) delay(REACH_INTERVAL)
            }
        }
        val rotation = settings.rotation ?: return
        contexts.forEach { tls -> val _ = context.scope.launch { follow(rotation, tls) } }
    }

    suspend fun close(): Boolean = try {
        session.pubSub?.close()
        connection.drained(settings.drainTimeout)
    } finally {
        withContext(NonCancellable) { shut() }
    }

    private suspend fun shut() {
        withContext(context.dispatcher) { connection.close() }
    }

    private suspend fun follow(rotation: TlsRotation, tls: TlsContext) {
        rotation.follow(
            context = tls,
            report = { result -> report(tls, result) },
            rotate = { identities, anchors ->
                tls.rotate(identities = identities.ifEmpty { null }, anchors = anchors)
            },
        )
    }

    private fun report(tls: TlsContext, result: RotationResult) {
        val others = refused.value - tls
        refused.value = (others + tls).takeIf { result is RotationResult.Refused } ?: others
        eventOf(result)?.let(announced::send)
    }

    private fun eventOf(result: RotationResult): RedisEvent? = when (result) {
        is RotationResult.Rotated -> RedisEvent.TlsRotated(server = label, expiresAt = result.expiresAt)
        RotationResult.Recovered -> null
        is RotationResult.Refused -> RedisEvent.TlsRefused(server = label, reason = "${result.failure}")
    }
}
