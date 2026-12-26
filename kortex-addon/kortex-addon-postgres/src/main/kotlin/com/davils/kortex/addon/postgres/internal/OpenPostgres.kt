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
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.postgres.PostgresConfiguration
import com.davils.kortex.addon.postgres.PostgresEvent
import com.davils.kortex.addon.postgres.PostgresSession
import com.davils.kortex.core.configuration.RotationResult
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseState
import com.davils.kostgres.notification.NotifierState
import com.davils.kostgres.outbox.Publisher
import com.davils.kostgres.outbox.Relay
import com.davils.kostgres.outbox.RelayState
import com.davils.krypt.tls.TlsContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val REACH_INTERVAL: Duration = 1.seconds

internal class OpenPostgres(
    val session: PostgresSession,
    val coordination: Coordination?,
    private val databases: Databases,
    private val settings: PostgresConfiguration,
    private val announced: HeldEvents<PostgresEvent>,
) {
    private val relays: MutableStateFlow<Relay?> = MutableStateFlow(null)
    private val refused: MutableStateFlow<Boolean> = MutableStateFlow(false)

    suspend fun check(): Health {
        val checks = databases.all.map { database -> database.check() }
        val worst = checks.firstOrNull { health -> health.status == HealthStatus.Down }
            ?: checks.firstOrNull { health -> health.status == HealthStatus.Degraded }
        val troubles = listOf(
            listOfNotNull(relays.value).any { relay -> relay.state.value == RelayState.Failing },
            listOfNotNull(session.notifier).any { notifier -> notifier.state.value == NotifierState.Reconnecting },
            refused.value,
        )
        val troubled = Health.degraded(ReasonCode.StateMatched).takeIf { true in troubles }
        val isAwaited = databases.all.any { database -> database.state.value == DatabaseState.Created }
        val awaited = Health.down(ReasonCode.CheckFailed).takeIf { isAwaited }
        return awaited ?: worst ?: troubled ?: Health.Up
    }

    fun reach(scope: CoroutineScope) {
        val awaited = databases.all.filter { database -> database.state.value == DatabaseState.Created }
        awaited.forEach { database -> val _ = scope.launch { reached(database) } }
    }

    fun relay(scope: CoroutineScope, publisher: Publisher) {
        relays.value = session.outbox?.relay(scope, publisher)
    }

    fun rotate(context: AddonContext) {
        val rotation = settings.rotation
        val tls = session.database.configuration.tls.context
        if (rotation == null || tls == null) return
        val _ = context.scope.launch { follow(rotation, tls) }
    }

    suspend fun close(timeout: Duration): Boolean = try {
        val isRelayed = relays.value?.stop(timeout) != false
        session.notifier?.close()
        val drained = databases.all.map { database -> database.drain(timeout) }
        isRelayed && false !in drained
    } finally {
        withContext(NonCancellable) { databases.shut(also = session.exposed) }
    }

    private suspend fun reached(database: Database) {
        while (database.state.value == DatabaseState.Created) {
            if (database.connect() is Outcome.Failure) delay(REACH_INTERVAL)
        }
    }

    private suspend fun follow(rotation: TlsRotation, tls: TlsContext) {
        val name = session.database.configuration.name
        rotation.follow(
            context = tls,
            report = { result ->
                refused.value = result is RotationResult.Refused
                eventOf(name, result)?.let(announced::send)
            },
            rotate = { identities, anchors ->
                val outcomes = databases.all.map { database ->
                    database.rotateTls(identities = identities.ifEmpty { null }, anchors = anchors)
                }
                val isTaken = outcomes.all { outcome -> outcome is Outcome.Success }
                check(isTaken) { "The database refused the certificates" }
            },
        )
    }

    private fun eventOf(name: String, result: RotationResult): PostgresEvent? = when (result) {
        is RotationResult.Rotated -> PostgresEvent.TlsRotated(database = name, expiresAt = result.expiresAt)
        RotationResult.Recovered -> null
        is RotationResult.Refused -> PostgresEvent.TlsRefused(database = name, reason = "${result.failure}")
    }
}
