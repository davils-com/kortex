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

package com.davils.kortex.store.internal.replication

import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.Txn
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration.Companion.nanoseconds

private const val WRITE: Int = 0
private const val COMPACT: Int = 1
private const val GRANT: Int = 2
private const val REVOKE: Int = 3
private const val RENEW: Int = 4

private const val RANGE: Int = 0
private const val PUT: Int = 1
private const val DELETE: Int = 2

private const val SINGLE: Int = 0
private const val PREFIX: Int = 1
private const val BETWEEN: Int = 2
private const val FROM: Int = 3
private const val ALL: Int = 4

private const val VALUE: Int = 0
private const val VERSION: Int = 1
private const val CREATE_REVISION: Int = 2
private const val MOD_REVISION: Int = 3
private const val LEASE: Int = 4

private const val NO_REVISION: Long = -1L

private val commands: Map<Int, (WireCommand, ByteString) -> Command<*>> = mapOf(
    WRITE to { wire, request ->
        val txn = Txn(
            compares = wire.compares.map(::compareOf),
            success = wire.success.map(::operationOf),
            failure = wire.failure.map(::operationOf),
        )
        Command.Write(request = request, txn = txn)
    },
    COMPACT to { wire, request -> Command.Compact(request = request, revision = Revision(wire.revision)) },
    GRANT to { wire, request ->
        Command.Grant(request = request, lease = LeaseId(wire.lease), ttl = wire.ttl.nanoseconds, owner = wire.owner)
    },
    REVOKE to { wire, request -> Command.Revoke(request = request, lease = LeaseId(wire.lease)) },
    RENEW to { wire, request -> Command.Renew(request = request, lease = LeaseId(wire.lease)) },
)

private val operations: Map<Int, (WireOperation) -> Operation> = mapOf(
    RANGE to { wire ->
        Operation.Range(
            range = rangeOf(checkNotNull(wire.range) { "A range names its keys" }),
            limit = wire.limit,
            revision = wire.revision.takeIf { revision -> revision != NO_REVISION }?.let(::Revision),
            isKeysOnly = wire.isKeysOnly,
            isCountOnly = wire.isCountOnly,
        )
    },
    PUT to { wire ->
        Operation.Put(
            key = keyOf(wire.key),
            value = ByteString(checkNotNull(wire.value) { "A put names its value" }),
            lease = wire.lease.takeIf { lease -> lease > 0L }?.let(::LeaseId),
            isPreviousReturned = wire.isPreviousReturned,
        )
    },
    DELETE to { wire ->
        Operation.Delete(
            range = rangeOf(checkNotNull(wire.range) { "A delete names its keys" }),
            isPreviousReturned = wire.isPreviousReturned,
        )
    },
)

private val ranges: Map<Int, (WireRange) -> KeyRange> = mapOf(
    SINGLE to { wire -> KeyRange.Single(keyOf(wire.start)) },
    PREFIX to { wire -> KeyRange.Prefix(keyOf(wire.start)) },
    BETWEEN to { wire -> KeyRange.Between(start = keyOf(wire.start), end = keyOf(wire.end)) },
    FROM to { wire -> KeyRange.From(keyOf(wire.start)) },
    ALL to { _ -> KeyRange.All },
)

private val compares: Map<Int, (WireCompare, Key, Comparison) -> Compare> = mapOf(
    VALUE to { wire, key, comparison ->
        Compare.Value(key = key, comparison = comparison, value = ByteString(checkNotNull(wire.value) { "No value" }))
    },
    VERSION to { wire, key, comparison -> Compare.Version(key = key, comparison = comparison, version = wire.number) },
    CREATE_REVISION to { wire, key, comparison ->
        Compare.CreateRevision(key = key, comparison = comparison, revision = Revision(wire.number))
    },
    MOD_REVISION to { wire, key, comparison ->
        Compare.ModRevision(key = key, comparison = comparison, revision = Revision(wire.number))
    },
    LEASE to { wire, key, comparison ->
        Compare.Lease(
            key = key,
            comparison = comparison,
            lease = wire.number.takeIf { lease -> lease > 0L }?.let(::LeaseId),
        )
    },
)

internal fun wireOf(command: Command<*>): WireCommand {
    val request = command.request.toByteArray()
    return when (command) {
        is Command.Write -> WireCommand(
            kind = WRITE,
            request = request,
            compares = command.txn.compares.map(::wireOf),
            success = command.txn.success.map(::wireOf),
            failure = command.txn.failure.map(::wireOf),
        )

        is Command.Compact -> WireCommand(kind = COMPACT, request = request, revision = command.revision.value)

        is Command.Grant -> WireCommand(
            kind = GRANT,
            request = request,
            lease = command.lease.value,
            ttl = command.ttl.inWholeNanoseconds,
            owner = command.owner,
        )

        is Command.Revoke -> WireCommand(kind = REVOKE, request = request, lease = command.lease.value)

        is Command.Renew -> WireCommand(kind = RENEW, request = request, lease = command.lease.value)
    }
}

internal fun commandOf(wire: WireCommand): Command<*> {
    val reader = checkNotNull(commands[wire.kind]) { "A command of an unknown kind" }
    return reader(wire, ByteString(wire.request))
}

private fun wireOf(operation: Operation): WireOperation = when (operation) {
    is Operation.Range -> WireOperation(
        kind = RANGE,
        range = wireOf(operation.range),
        limit = operation.limit,
        revision = operation.revision?.value ?: NO_REVISION,
        isKeysOnly = operation.isKeysOnly,
        isCountOnly = operation.isCountOnly,
    )

    is Operation.Put -> WireOperation(
        kind = PUT,
        key = operation.key.bytes.toByteArray(),
        value = operation.value.toByteArray(),
        lease = operation.lease?.value ?: 0L,
        isPreviousReturned = operation.isPreviousReturned,
    )

    is Operation.Delete -> WireOperation(
        kind = DELETE,
        range = wireOf(operation.range),
        isPreviousReturned = operation.isPreviousReturned,
    )
}

private fun operationOf(wire: WireOperation): Operation {
    val reader = checkNotNull(operations[wire.kind]) { "An operation of an unknown kind" }
    return reader(wire)
}

private fun wireOf(range: KeyRange): WireRange = when (range) {
    is KeyRange.Single -> WireRange(kind = SINGLE, start = range.key.bytes.toByteArray())

    is KeyRange.Prefix -> WireRange(kind = PREFIX, start = range.prefix.bytes.toByteArray())

    is KeyRange.Between -> WireRange(
        kind = BETWEEN,
        start = range.start.bytes.toByteArray(),
        end = range.end.bytes.toByteArray(),
    )

    is KeyRange.From -> WireRange(kind = FROM, start = range.start.bytes.toByteArray())

    KeyRange.All -> WireRange(kind = ALL)
}

private fun rangeOf(wire: WireRange): KeyRange {
    val reader = checkNotNull(ranges[wire.kind]) { "A range of an unknown kind" }
    return reader(wire)
}

private fun wireOf(compare: Compare): WireCompare {
    val key = compare.key.bytes.toByteArray()
    val comparison = compare.comparison.ordinal
    return when (compare) {
        is Compare.Value -> WireCompare(
            kind = VALUE,
            key = key,
            comparison = comparison,
            value = compare.value.toByteArray(),
        )

        is Compare.Version -> WireCompare(kind = VERSION, key = key, comparison = comparison, number = compare.version)

        is Compare.CreateRevision -> WireCompare(
            kind = CREATE_REVISION,
            key = key,
            comparison = comparison,
            number = compare.revision.value,
        )

        is Compare.ModRevision -> WireCompare(
            kind = MOD_REVISION,
            key = key,
            comparison = comparison,
            number = compare.revision.value,
        )

        is Compare.Lease -> WireCompare(
            kind = LEASE,
            key = key,
            comparison = comparison,
            number = compare.lease?.value ?: 0L,
        )
    }
}

private fun compareOf(wire: WireCompare): Compare {
    val reader = checkNotNull(compares[wire.kind]) { "A comparison of an unknown kind" }
    return reader(wire, keyOf(wire.key), Comparison.entries[wire.comparison])
}

private fun keyOf(bytes: ByteArray?): Key = Key(ByteString(bytes ?: ByteArray(0)))
