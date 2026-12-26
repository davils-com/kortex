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
import com.davils.krypt.keystore.Identity
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.TrustAnchor
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Loads the [material] of a TLS endpoint again every [interval], so that a certificate an operator, a sidecar or
 * cert-manager replaced is taken over without a restart.
 *
 * An addon that takes one hands the identity and the anchors to its client once they changed. Material that is missing,
 * broken or half written, such as a certificate whose key has not arrived yet, changes nothing: the last good material
 * stays and the next turn tries again.
 *
 * Immutable and thread-safe.
 *
 * @param materials loads the material.
 * @property material the key material; its [TlsMaterial.domainAnchors] are not rotated.
 * @property interval how often the material is loaded, from [MINIMUM_INTERVAL] to [MAXIMUM_INTERVAL].
 * @throws IllegalArgumentException if [interval] is out of range.
 * @since 1.0.0
 */
public class TlsRotation(
    private val materials: Materials,
    public val material: TlsMaterial,
    public val interval: Duration = DEFAULT_INTERVAL,
) {
    init {
        require(isInterval(interval)) { "The interval must be from $MINIMUM_INTERVAL to $MAXIMUM_INTERVAL" }
    }

    /**
     * Follows the material until the coroutine is cancelled.
     *
     * @param context the context the endpoint started with, whose material is not reported again.
     * @param report hears about every change; a failure only once until it changes.
     * @param rotate takes over the identities and the anchors; foreign code, whose failure is reported as
     * [MaterialFailure.Refused] and tried again.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun follow(
        context: TlsContext,
        report: (RotationResult) -> Unit,
        rotate: suspend (identities: List<Identity>, anchors: List<TrustAnchor>) -> Unit,
    ) {
        val configuration = context.configuration
        var current = configuration.identities to configuration.trust.anchors
        var refused: MaterialFailure? = null
        while (true) {
            delay(interval)
            val outcome = turn(current, rotate)
            val failure = outcome.failureOrNull()
            val next = outcome.getOrNull() ?: current
            val isRecovered = failure == null && refused != null && next == current
            if (isRecovered) report(RotationResult.Recovered)
            if (next != current) report(RotationResult.Rotated(expiryOf(next.first)))
            if (failure != null && failure != refused) report(RotationResult.Refused(failure))
            refused = failure
            current = next
        }
    }

    override fun toString(): String = "TlsRotation(material=$material, interval=$interval)"

    private suspend fun turn(
        current: Pair<List<Identity>, List<TrustAnchor>>,
        rotate: suspend (identities: List<Identity>, anchors: List<TrustAnchor>) -> Unit,
    ): Outcome<Pair<List<Identity>, List<TrustAnchor>>, MaterialFailure> {
        val outcome = load()
        val changed = outcome.getOrNull()?.takeIf { loaded -> loaded != current }
        val refused = changed?.let { loaded ->
            attempted { rotate(loaded.first, loaded.second) }.exceptionOrNull()
        }
        return outcome.takeIf { refused == null } ?: Outcome.Failure(MaterialFailure.Refused)
    }

    private suspend fun load(): Outcome<Pair<List<Identity>, List<TrustAnchor>>, MaterialFailure> {
        val identity = material.identity?.let { described -> materials.identity(described) }
        val anchors = materials.anchors(material.anchors)
        val failure = identity?.failureOrNull() ?: anchors.failureOrNull()
        val loaded = listOfNotNull(identity?.getOrNull()) to anchors.getOrNull().orEmpty()
        return failure?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(loaded)
    }

    private fun expiryOf(identities: List<Identity>): Instant? {
        val expiries = identities.flatMap(Identity::chain).map(Certificate::notAfter)
        return expiries.minOrNull()
    }

    /**
     * The limits of a rotation.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The shortest interval.
         *
         * @since 1.0.0
         */
        public val MINIMUM_INTERVAL: Duration = 1.seconds

        /**
         * The interval unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_INTERVAL: Duration = 1.minutes

        /**
         * The longest interval.
         *
         * @since 1.0.0
         */
        public val MAXIMUM_INTERVAL: Duration = 24.hours

        /**
         * Tells whether [interval] is in the range of a rotation.
         *
         * @param interval the interval.
         * @return `true` if it is.
         * @since 1.0.0
         */
        public fun isInterval(interval: Duration): Boolean = interval in MINIMUM_INTERVAL..MAXIMUM_INTERVAL
    }
}
