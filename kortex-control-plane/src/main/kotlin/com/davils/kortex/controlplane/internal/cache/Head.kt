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

package com.davils.kortex.controlplane.internal.cache

import com.davils.kore.core.outcome.Outcome
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.namespace.Namespace
import kotlinx.io.bytestring.ByteString

internal class Head(val revision: Long, val cluster: Long) {
    fun isRewoundFrom(before: Snapshot<*>): Boolean {
        val isOther = before.cluster != Snapshot.NO_CLUSTER && before.cluster != cluster
        return isOther || revision < before.revision
    }
}

internal suspend fun Namespace.headOf(prefix: ByteString): Head {
    val counted = kv.get(prefix) {
        prefix()
        isCountOnly = true
    }
    return Head(revision = counted.header.revision, cluster = counted.header.clusterId)
}

internal suspend fun Namespace.isKept(prefix: ByteString, revision: Long): Boolean {
    val read = attempt {
        kv.get(prefix) {
            prefix()
            isCountOnly = true
            this.revision = revision
        }
    }
    return read is Outcome.Success
}
