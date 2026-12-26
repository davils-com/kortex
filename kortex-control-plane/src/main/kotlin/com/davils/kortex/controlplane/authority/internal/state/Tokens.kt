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

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.random.Entropy
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.JoinToken
import com.davils.kortex.controlplane.internal.registry.revokedUnless
import com.davils.krypt.core.ConstantTime
import com.davils.krypt.core.SecretText
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.kv.KeyValue
import com.davils.kvant.core.txn.TxnResult
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration

private const val ID_BYTES: Int = 8
private const val SECRET_BYTES: Int = 32
private const val SEPARATOR: Char = '.'
private const val ABSENT: Long = 0L
private const val NO_LEASE: Long = 0L

private val encoding: Base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

private fun isHex(char: Char): Boolean = char in '0'..'9' || char in 'a'..'f'

internal class Tokens(private val client: EtcdClient, private val crypto: Crypto, private val entropy: Entropy) {
    private val clock: Clock get() = crypto.environment.clock

    suspend fun create(subject: SpiffeId, ttl: Duration, by: String? = null): Outcome<JoinToken, AuthorityFailure> {
        val id = entropy.nextBytes(ID_BYTES).toHexString()
        val secret = entropy.nextBytes(SECRET_BYTES)
        val digest = crypto.digests.digest(ByteString(secret))
        val encoded = encoding.encodeToByteArray(secret)
        val text = (id + SEPARATOR).toCharArray() + encoded.map { byte -> byte.toInt().toChar() }
        secret.fill(0)
        val expiresAt = (clock.now() + ttl).toEpochMilliseconds()
        val bytes = digest.toByteArray()
        val record = encoded(WireToken(digest = bytes, id = subject.text, expiresAt = expiresAt, by = by))
        val isKept = kept(key = Paths.token(id), record = record, ttl = ttl)
        val token = JoinToken(id = id, subject = subject, text = SecretText.adopt(text))
        if (!isKept) token.text.destroy()
        return Outcome.Success(token).takeIf { isKept } ?: Outcome.Failure(AuthorityFailure.Unavailable)
    }

    suspend fun <T> consume(
        token: String,
        use: suspend (SpiffeId) -> Outcome<T, AuthorityFailure>,
    ): Outcome<T, AuthorityFailure> = when (val held = heldOf(token)) {
        is Outcome.Success -> used(held.value, use(held.value.subject))
        is Outcome.Failure -> held
    }

    private suspend fun <T> used(held: Held, result: Outcome<T, AuthorityFailure>): Outcome<T, AuthorityFailure> {
        val failure = result.getOrNull()?.let { _ -> removalFailureOf(held) }
        return failure?.let { found -> Outcome.Failure(found) } ?: result
    }

    private suspend fun heldOf(token: String): Outcome<Held, AuthorityFailure> {
        val (id, secret) = readOf(token) ?: return Outcome.Failure(AuthorityFailure.InvalidToken)
        val found = attempt {
            client.kv
                .get(Paths.token(id))
                .kvs
                .firstOrNull()
        }
        val held = found.getOrNull()?.let { kept -> heldBy(kept, secret) }
        secret.fill(0)
        val failure = AuthorityFailure.Unavailable.takeIf { found is Outcome.Failure } ?: AuthorityFailure.InvalidToken
        return held?.let { known -> Outcome.Success(known) } ?: Outcome.Failure(failure)
    }

    private suspend fun kept(key: ByteString, record: ByteString, ttl: Duration): Boolean {
        val lease = attempt { client.leases.grant(ttl) }.getOrNull() ?: return false
        val written = client.revokedUnless(lease = lease.id, isKept = ::isStored) {
            attempt {
                client.kv.txn {
                    whenever { createRevision(key) eq ABSENT }
                    then { put(key, record) { this.lease = lease.id } }
                }
            }
        }
        return isStored(written)
    }

    private fun isStored(written: Outcome<TxnResult, EtcdFailure>): Boolean = written.getOrNull()?.isSucceeded == true

    private fun readOf(token: String): Pair<String, ByteArray>? {
        val parts = token.split(SEPARATOR).takeIf { found -> found.size == 2 } ?: return null
        val id = parts.first().takeIf { part -> part.length == ID_BYTES * 2 && part.all(::isHex) }
        val decoded = isolated { encoding.decode(parts.last()) }
        val secret = decoded.getOrNull()?.takeIf { bytes -> bytes.size == SECRET_BYTES }
        return pairOf(id = id, secret = secret)
    }

    private fun pairOf(id: String?, secret: ByteArray?): Pair<String, ByteArray>? {
        if (id == null || secret == null) return null
        return id to secret
    }

    private suspend fun heldBy(kept: KeyValue, secret: ByteArray): Held? =
        matchingOf(kept, secret)?.let { record -> heldOf(kept, record) }

    private fun heldOf(kept: KeyValue, record: WireToken): Held? {
        val subject = SpiffeId.parse(record.id).getOrNull()
        return subject?.let { named -> Held(entry = kept, subject = named) }
    }

    private suspend fun matchingOf(kept: KeyValue, secret: ByteArray): WireToken? {
        val record = isolated { tokenOf(kept.value) }.getOrNull()
        val digest = crypto.digests.digest(ByteString(secret))
        val matching = record?.takeIf { found ->
            ConstantTime.equals(first = digest, second = ByteString(found.digest))
        }
        return matching?.takeIf { found -> clock.now().toEpochMilliseconds() < found.expiresAt }
    }

    private suspend fun removalFailureOf(held: Held): AuthorityFailure? {
        val entry = held.entry
        val removal = attempt {
            client.kv.txn {
                whenever { modRevision(entry.key) eq entry.modRevision }
                then { delete(entry.key) }
            }
        }
        val isRemoved = removal.getOrNull()?.isSucceeded == true
        if (isRemoved && entry.lease != NO_LEASE) attempt { client.leases.revoke(entry.lease) }
        val refusal = AuthorityFailure.Unavailable.takeIf { removal is Outcome.Failure }
            ?: AuthorityFailure.InvalidToken
        return refusal.takeUnless { isRemoved }
    }

    private class Held(val entry: KeyValue, val subject: SpiffeId)
}
