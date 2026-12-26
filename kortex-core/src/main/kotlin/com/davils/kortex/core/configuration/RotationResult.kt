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

package com.davils.kortex.core.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.krypt.keystore.material.MaterialFailure
import kotlin.time.Instant

/**
 * What became of the material a [TlsRotation] loaded.
 *
 * @since 1.0.0
 */
@DavilsInternal
public sealed interface RotationResult {
    /**
     * The endpoint uses new material.
     *
     * @property expiresAt when the first certificate of the endpoint expires, or `null` if it presents none.
     * @since 1.0.0
     */
    public class Rotated(public val expiresAt: Instant?) : RotationResult {
        override fun toString(): String = "Rotated(expiresAt=${expiresAt ?: "none"})"
    }

    /**
     * The material that was refused before is the one in use again, so nothing had to change.
     *
     * @since 1.0.0
     */
    public data object Recovered : RotationResult

    /**
     * The material could not be loaded or taken over, and the endpoint keeps what it has.
     *
     * @property failure why.
     * @since 1.0.0
     */
    public class Refused(public val failure: MaterialFailure) : RotationResult {
        override fun toString(): String = "Refused($failure)"
    }
}
