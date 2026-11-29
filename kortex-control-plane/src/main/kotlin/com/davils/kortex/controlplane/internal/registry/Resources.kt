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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kore.core.failure.contained
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Limits
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.get
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.serialization.json.Json

private val json: Json = Json { ignoreUnknownKeys = true }

internal class Resources<T>(private val client: StoreClient, private val kind: Kind<T>) {
    suspend fun list(): Outcome<Listed<T>, ControlPlaneFailure> {
        val range = Operation.Range(KeyRange.Prefix(kind.prefix), limit = Limits.MAX_RANGE_LIMIT)
        return client.range(range).then { found ->
            Outcome.Success(Listed(items = found.values.mapNotNull(::resourceOf), revision = found.revision.value))
        }
    }

    suspend fun get(name: String): Outcome<Stored<T>, ControlPlaneFailure> =
        client.get(kind.keyOf(name)).then { found -> foundOrMissing(found?.let(::storedOf)) }

    suspend fun put(resource: T, lease: LeaseId? = null, fence: Compare? = null): Outcome<T, ControlPlaneFailure> {
        val key = kind.keyOf(kind.nameOf(resource))
        val encoded = json.encodeToString(kind.serializer, kind.versioned(resource, null)).encodeToByteString()
        if (encoded.size > Limits.MAX_VALUE_BYTES) return Outcome.Failure(ControlPlaneFailure.Invalid)
        val version = kind.versionOf(resource)
        val current = version?.let { known -> Compare.ModRevision(key, Comparison.Equal, Revision(known)) }
            ?: Compare.CreateRevision(key, Comparison.Equal, Revision.NONE)
        val write = Operation.Put(key = key, value = encoded, lease = lease)
        val txn = Txn(compares = listOfNotNull(current, fence), success = listOf(write))
        return client.txn(txn).then { done ->
            val written = kind.versioned(resource, done.revision.value)
            Outcome.Success(written).takeIf { done.isSucceeded } ?: Outcome.Failure(ControlPlaneFailure.Conflict)
        }
    }

    suspend fun delete(name: String, version: Long?, fence: Compare? = null): Outcome<Unit, ControlPlaneFailure> =
        client.get(kind.keyOf(name)).then { found ->
            found?.let { kept ->
                removed(
                    found = kept,
                    version = version,
                    fence = fence,
                )
            } ?: Outcome.Failure(ControlPlaneFailure.Missing)
        }

    private suspend fun removed(found: KeyValue, version: Long?, fence: Compare?): Outcome<Unit, ControlPlaneFailure> {
        val expected = Revision(version ?: found.modRevision.value)
        val unchanged = Compare.ModRevision(found.key, Comparison.Equal, expected)
        val removal = Operation.Delete(KeyRange.Single(found.key))
        val txn = Txn(compares = listOfNotNull(unchanged, fence), success = listOf(removal))
        return client.txn(txn).then { done ->
            Outcome.Success(Unit).takeIf { done.isSucceeded } ?: Outcome.Failure(ControlPlaneFailure.Conflict)
        }
    }

    fun watch(after: Long?): Flow<Change<T>> {
        val events = client.watch(KeyRange.Prefix(kind.prefix), after?.let { revision -> Revision(revision + 1) })
        return events.mapNotNull(::changeOf)
    }

    private fun changeOf(event: WatchEvent): Change<T>? = when (event) {
        is WatchEvent.Put -> resourceOf(
            event.value,
        )?.let { resource -> Change.Put(revision = event.value.modRevision.value, resource = resource) }

        is WatchEvent.Delete -> Change.Deleted(revision = event.revision.value, name = kind.resourceOf(event.key))

        is WatchEvent.Cancelled -> Change.Cancelled(revision = 0L)
    }

    private fun storedOf(found: KeyValue): Stored<T>? = resourceOf(
        found,
    )?.let { resource -> Stored(resource = resource, lease = found.lease) }

    private fun resourceOf(found: KeyValue): T? {
        val decoded = contained { json.decodeFromString(kind.serializer, found.value.toByteArray().decodeToString()) }
        return decoded.getOrNull()?.let { resource -> kind.versioned(resource, found.modRevision.value) }
    }
}

private inline fun <T, R> Outcome<T, StoreFailure>.then(
    next: (T) -> Outcome<R, ControlPlaneFailure>,
): Outcome<R, ControlPlaneFailure> = when (this) {
    is Outcome.Success -> next(value)
    is Outcome.Failure -> Outcome.Failure(failureOf(failure))
}

private fun <R> foundOrMissing(found: R?): Outcome<R, ControlPlaneFailure> =
    found?.let { kept -> Outcome.Success(kept) } ?: Outcome.Failure(ControlPlaneFailure.Missing)

internal fun failureOf(failure: StoreFailure): ControlPlaneFailure {
    val isInvalid = failure is StoreFailure.QuotaExceeded || failure is StoreFailure.TooLarge
    val isMissing = failure is StoreFailure.LeaseNotFound
    return ControlPlaneFailure.Invalid.takeIf { isInvalid }
        ?: ControlPlaneFailure.Missing.takeIf { isMissing }
        ?: ControlPlaneFailure.Unavailable
}
