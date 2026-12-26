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

package com.davils.kortex.addon.authservice.internal.login

import com.davils.kortex.addon.authservice.internal.session.Devices
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleScope
import com.davils.kortex.addon.authservice.internal.throttle.Throttles
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.core.encoding.Base64
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class Guard(private val tools: Toolbox, private val rules: LoginRules) {
    suspend fun step(transaction: Transaction, tenant: Uuid, account: String, origin: Origin): Step {
        val at = tools.clock.now()
        val sent = origin.token?.let { token -> tools.tokens.digestOrNull(token) }
        val owner = Uuid.parseOrNull(account)
        val devices = owner?.let { id -> Devices(transaction = transaction, tenant = tenant, account = id) }
        val known = sent?.takeIf { digest -> devices?.recognize(digest, at) == true }
        val subject = known?.let { digest -> "$account ${Base64.encode(digest)}" } ?: account
        val subjects = Subjects(account = digest(subject), network = digest(origin.network))
        return Step(tenant = tenant, subjects = subjects, origin = origin, at = at, device = known)
    }

    suspend fun charge(transaction: Transaction, step: Step): Instant? =
        chargeNetwork(transaction, step) ?: Throttles(transaction, step.tenant).charge(
            scope = ThrottleScope.Account,
            subject = step.subjects.account,
            rule = rules.account,
            at = step.at,
        )

    suspend fun chargeNetwork(transaction: Transaction, step: Step): Instant? =
        Throttles(transaction, step.tenant).charge(
            scope = ThrottleScope.Network,
            subject = step.subjects.network,
            rule = rules.network,
            at = step.at,
        )

    suspend fun chargeMessage(transaction: Transaction, tenant: Uuid, recipient: String): Instant? =
        Throttles(transaction, tenant).charge(
            scope = ThrottleScope.Message,
            subject = digest(recipient),
            rule = rules.message,
            at = tools.clock.now(),
        )

    suspend fun refund(transaction: Transaction, step: Step) {
        Throttles(transaction, step.tenant).refund(ThrottleScope.Network, step.subjects.network)
    }

    suspend fun forgive(transaction: Transaction, step: Step) {
        Throttles(transaction, step.tenant).forgive(ThrottleScope.Account, step.subjects.account)
    }

    private suspend fun digest(text: String): ByteString =
        tools.crypto.digests.digest(data = text.encodeToByteString(), algorithm = DigestAlgorithm.Sha256)
}
