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

package com.davils.kortex.core.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.keystore.material.MaterialFailure
import kotlinx.coroutines.delay
import kotlin.time.Duration

/**
 * Loads the [KeyRing] the secret text [name] holds again every [interval], so that a key an operator or a vault agent
 * added is taken over without a restart.
 *
 * A ring that is missing, broken or half written changes nothing: the last good one stays and the next turn tries
 * again.
 *
 * Immutable and thread-safe.
 *
 * @param materials loads the text.
 * @property name the name of the text.
 * @property interval how often the text is loaded, in the range of a [TlsRotation].
 * @throws IllegalArgumentException if [interval] is out of range.
 * @since 1.0.0
 */
public class KeyRingRotation(
    private val materials: Materials,
    public val name: String,
    public val interval: Duration = TlsRotation.DEFAULT_INTERVAL,
) {
    init {
        require(TlsRotation.isInterval(interval)) {
            "The interval must be from ${TlsRotation.MINIMUM_INTERVAL} to ${TlsRotation.MAXIMUM_INTERVAL}"
        }
    }

    /**
     * Loads the ring once.
     *
     * @return the ring, or why it could not be loaded.
     * @since 1.0.0
     */
    public suspend fun load(): Outcome<KeyRing, MaterialFailure> = when (val secret = materials.secret(name)) {
        is Outcome.Success -> secret.value.use(KeyRing::parse)
        is Outcome.Failure -> secret
    }

    /**
     * Follows the ring until the coroutine is cancelled.
     *
     * @param ring the ring the addon started with, which is not reported again.
     * @param report hears about every change; a failure only once until it changes.
     * @param rotate takes over the new ring; foreign code, whose failure is reported as [MaterialFailure.Refused] and
     * tried again.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun follow(ring: KeyRing, report: (RotationResult) -> Unit, rotate: suspend (KeyRing) -> Unit) {
        var current = ring
        var refused: MaterialFailure? = null
        while (true) {
            delay(interval)
            val outcome = turn(current, rotate)
            val failure = outcome.failureOrNull()
            val next = outcome.getOrNull() ?: current
            val isRecovered = failure == null && refused != null && next == current
            if (isRecovered) report(RotationResult.Recovered)
            if (next != current) report(RotationResult.Rotated(expiresAt = null))
            if (failure != null && failure != refused) report(RotationResult.Refused(failure))
            refused = failure
            current = next
        }
    }

    override fun toString(): String = "KeyRingRotation(name=$name, interval=$interval)"

    private suspend fun turn(current: KeyRing, rotate: suspend (KeyRing) -> Unit): Outcome<KeyRing, MaterialFailure> {
        val outcome = load()
        val changed = outcome.getOrNull()?.takeIf { loaded -> loaded != current }
        val refused = changed?.let { loaded -> attempted { rotate(loaded) }.exceptionOrNull() }
        return outcome.takeIf { refused == null } ?: Outcome.Failure(MaterialFailure.Refused)
    }
}
