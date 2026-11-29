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

@file:OptIn(ExperimentalStdlibApi::class)

package com.davils.kortex.authority.internal.state

import com.davils.kore.core.failure.contained
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.random.Entropy
import com.davils.kortex.authority.AuthorityFailure
import com.davils.kortex.authority.JoinToken
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.Operation
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.Txn
import com.davils.kortex.store.get
import com.davils.kortex.store.put
import com.davils.krypt.core.ConstantTime
import com.davils.krypt.core.SecretText
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64
import kotlin.time.Duration

private const val ID_BYTES: Int = 8
private const val SECRET_BYTES: Int = 32
private const val SEPARATOR: Char = '.'

private val encoding: Base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

private fun isHex(char: Char): Boolean = char in '0'..'9' || char in 'a'..'f'

internal class Tokens(private val client: StoreClient, private val crypto: Crypto, private val entropy: Entropy) {
    suspend fun create(subject: SpiffeId, ttl: Duration): Outcome<JoinToken, AuthorityFailure> {
        val id = entropy.nextBytes(ID_BYTES).toHexString()
        val secret = entropy.nextBytes(SECRET_BYTES)
        val digest = crypto.digests.digest(ByteString(secret))
        val encoded = encoding.encodeToByteArray(secret)
        val text = (id + SEPARATOR).toCharArray() + encoded.map { byte -> byte.toInt().toChar() }
        secret.fill(0)
        val lease = client.grant(ttl).getOrNull()
        val record = encoded(WireToken(digest = digest.toByteArray(), id = subject.text))
        val isKept = lease != null && client.put(Paths.token(id), record, lease.id).getOrNull() != null
        val token = JoinToken(id = id, subject = subject, text = SecretText.adopt(text))
        if (!isKept) token.text.destroy()
        return Outcome.Success(token).takeIf { isKept } ?: Outcome.Failure(AuthorityFailure.Unavailable)
    }

    suspend fun consume(token: String): Outcome<SpiffeId, AuthorityFailure> {
        val (id, secret) = readOf(token) ?: return Outcome.Failure(AuthorityFailure.InvalidToken)
        val found = client.get(Paths.token(id))
        val subject = found.getOrNull()?.let { kept -> consumed(kept, secret) }
        secret.fill(0)
        val failure = AuthorityFailure.Unavailable.takeIf { found is Outcome.Failure } ?: AuthorityFailure.InvalidToken
        return subject?.let { taken -> Outcome.Success(taken) } ?: Outcome.Failure(failure)
    }

    private fun readOf(token: String): Pair<String, ByteArray>? {
        val parts = token.split(SEPARATOR).takeIf { found -> found.size == 2 } ?: return null
        val id = parts.first().takeIf { part -> part.length == ID_BYTES * 2 && part.all(::isHex) }
        val decoded = contained { encoding.decode(parts.last()) }
        val secret = decoded.getOrNull()?.takeIf { bytes -> bytes.size == SECRET_BYTES }
        return pairOf(id = id, secret = secret)
    }

    private fun pairOf(id: String?, secret: ByteArray?): Pair<String, ByteArray>? {
        if (id == null || secret == null) return null
        return id to secret
    }

    private suspend fun consumed(kept: KeyValue, secret: ByteArray): SpiffeId? {
        val record = contained { tokenOf(kept.value) }.getOrNull() ?: return null
        val digest = crypto.digests.digest(ByteString(secret))
        val isMatching = ConstantTime.equals(first = digest, second = ByteString(record.digest))
        val unchanged = Compare.ModRevision(kept.key, Comparison.Equal, kept.modRevision)
        val removal = Txn(compares = listOf(unchanged), success = listOf(Operation.Delete(KeyRange.Single(kept.key))))
        val isTaken = isMatching && client.txn(removal).getOrNull()?.isSucceeded == true
        if (isTaken) kept.lease?.let { lease -> client.revoke(lease) }
        val parsed = SpiffeId.parse(record.id)
        return parsed.getOrNull()?.takeIf { isTaken }
    }
}
