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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.store.Lease
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.internal.Engine
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration

internal sealed interface Command<T> {
    val request: ByteString

    fun executed(engine: Engine): Outcome<T, StoreFailure>

    class Write(override val request: ByteString, val txn: Txn) : Command<TxnResult> {
        override fun executed(engine: Engine): Outcome<TxnResult, StoreFailure> = engine.txn(txn)
    }

    class Compact(override val request: ByteString, val revision: Revision) : Command<Revision> {
        override fun executed(engine: Engine): Outcome<Revision, StoreFailure> = engine.compact(revision)
    }

    class Grant(override val request: ByteString, val lease: LeaseId, val ttl: Duration, val owner: String?) :
        Command<Lease> {
        override fun executed(engine: Engine): Outcome<Lease, StoreFailure> =
            engine.grant(id = lease, ttl = ttl, owner = owner)
    }

    class Revoke(override val request: ByteString, val lease: LeaseId) : Command<Revision> {
        override fun executed(engine: Engine): Outcome<Revision, StoreFailure> = engine.revoke(lease)
    }

    class Renew(override val request: ByteString, val lease: LeaseId) : Command<Lease> {
        override fun executed(engine: Engine): Outcome<Lease, StoreFailure> = engine.renew(lease)
    }
}
