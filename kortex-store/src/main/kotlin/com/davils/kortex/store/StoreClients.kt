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

package com.davils.kortex.store

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import kotlinx.io.bytestring.ByteString

/**
 * Reads one key at the newest revision.
 *
 * @param key the key.
 * @return the key-value pair, or null when the key does not exist.
 * @since 1.0.0
 */
public suspend fun StoreClient.get(key: Key): Outcome<KeyValue?, StoreFailure> =
    range(Operation.Range(KeyRange.Single(key), limit = 1)).map { found -> found.values.firstOrNull() }

/**
 * Writes a value under a key.
 *
 * @param key the key.
 * @param value the value, at most [Limits.MAX_VALUE_BYTES] bytes.
 * @param lease the lease the key is bound to, or null.
 * @return the revision of the write.
 * @throws IllegalArgumentException when [value] is too large.
 * @since 1.0.0
 */
public suspend fun StoreClient.put(
    key: Key,
    value: ByteString,
    lease: LeaseId? = null,
): Outcome<Revision, StoreFailure> =
    put(Operation.Put(key = key, value = value, lease = lease)).map { written -> written.revision }

/**
 * Deletes one key.
 *
 * @param key the key.
 * @return whether the key existed.
 * @since 1.0.0
 */
public suspend fun StoreClient.delete(key: Key): Outcome<Boolean, StoreFailure> =
    delete(Operation.Delete(KeyRange.Single(key))).map { deleted -> deleted.deleted > 0L }
