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

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.kore.core.failure.attempted
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.x509.Certificate
import kotlinx.coroutines.delay
import kotlin.time.Duration

internal class Recording(private val repository: AuthorityRepository, private val pause: Duration) {
    suspend fun run(certificates: List<Certificate>) {
        certificates.forEach { certificate -> recorded(certificate) }
    }

    private suspend fun recorded(certificate: Certificate) {
        while (attempted { repository.record(certificate) }.isFailure) delay(pause)
    }
}
