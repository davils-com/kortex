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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.authority.AuthorityEvent
import com.davils.kortex.controlplane.authority.internal.ActionLimits
import com.davils.krypt.spiffe.SpiffeId
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import kotlinx.coroutines.withTimeoutOrNull

internal class IssuedQuota(
    private val client: EtcdClient,
    private val maxCertificates: Int,
    private val report: (AuthorityEvent) -> Unit,
) {
    @Volatile
    private var reported: String = ""

    suspend fun isExhausted(subject: SpiffeId): Boolean {
        val count = withTimeoutOrNull(ActionLimits.COUNT) { countOf(subject) } ?: 0L
        val isExhausted = count >= maxCertificates
        if (isExhausted) reportOnce(subject)
        if (!isExhausted && reported == subject.text) reported = ""
        return isExhausted
    }

    private suspend fun countOf(subject: SpiffeId): Long? {
        val counted = attempt {
            client.kv.get(Paths.issued(subject.text)) {
                prefix()
                isCountOnly = true
            }
        }
        return counted.getOrNull()?.count
    }

    private fun reportOnce(subject: SpiffeId) {
        if (reported == subject.text) return
        reported = subject.text
        report(AuthorityEvent.CertificateLimitReached(subject = subject, limit = maxCertificates))
    }
}
