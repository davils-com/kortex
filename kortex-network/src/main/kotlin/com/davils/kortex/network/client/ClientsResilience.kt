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

package com.davils.kortex.network.client

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.Serializable
import kotlin.time.Duration

private const val DEFAULT: String = "default"

/**
 * The resilience of the clients or of one target in the section `clients`, as a [ResilienceBuilder] reads it; a
 * property that is absent keeps its default.
 *
 * ```yaml
 * clients:
 *   resilience:
 *     maxAttempts: 2
 *   targets:
 *     payments:
 *       hosts: [payments-1.internal, payments-2.internal]
 *       resilience:
 *         retryRatio: 0.05
 * ```
 *
 * The bounds are checked when the section is applied.
 *
 * @property maxAttempts the most attempts of a call, the first one included.
 * @property retryRatio the retries one first attempt earns.
 * @property minRetriesPerSecond the retries always allowed.
 * @property retryWindow the time over which the budget counts.
 * @property throttleMultiplier how many more requests than accepted calls are made before the client throttles.
 * @property throttleWindow the time over which the throttle counts.
 * @since 1.0.0
 */
@Serializable
public class ClientsResilience(
    public val maxAttempts: Int? = null,
    public val retryRatio: Double? = null,
    public val minRetriesPerSecond: Double? = null,
    @Serializable(with = DurationText::class)
    public val retryWindow: Duration? = null,
    public val throttleMultiplier: Double? = null,
    @Serializable(with = DurationText::class)
    public val throttleWindow: Duration? = null,
) : Validatable {
    private val named: List<Pair<String, Any?>>
        get() = listOf(
            "maxAttempts" to maxAttempts,
            "retryRatio" to retryRatio,
            "minRetriesPerSecond" to minRetriesPerSecond,
            "retryWindow" to retryWindow,
            "throttleMultiplier" to throttleMultiplier,
            "throttleWindow" to throttleWindow,
        )

    override fun ValidationScope.validate() {
        val builder = ResilienceBuilder(Resilience.DEFAULT)
        applyTo(builder)
        builder.validate().errors.forEach { violation ->
            fail(
                "${violation.path} ${violation.message}",
                violation.code,
            )
        }
    }

    internal fun applyTo(builder: ResilienceBuilder) {
        maxAttempts?.let { attempts -> builder.maxAttempts = attempts }
        retryRatio?.let { ratio -> builder.retryRatio = ratio }
        minRetriesPerSecond?.let { rate -> builder.minRetriesPerSecond = rate }
        retryWindow?.let { window -> builder.retryWindow = window }
        throttleMultiplier?.let { multiplier -> builder.throttleMultiplier = multiplier }
        throttleWindow?.let { window -> builder.throttleWindow = window }
    }

    override fun equals(other: Any?): Boolean = other is ClientsResilience && named == other.named

    override fun hashCode(): Int = named.hashCode()

    override fun toString(): String {
        val shown = named.joinToString { (name, value) -> "$name=${value ?: DEFAULT}" }
        return "ClientsResilience($shown)"
    }
}
