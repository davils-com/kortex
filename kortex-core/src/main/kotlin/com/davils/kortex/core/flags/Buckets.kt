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

package com.davils.kortex.core.flags

import com.davils.kore.core.annotation.DavilsInternal
import java.security.MessageDigest

private const val BYTE_MASK: Int = 0xFF
private const val BITS: Int = 8
private const val BUCKET_BYTES: Int = 4

/**
 * Draws the bucket of [key] under [salt], from 0 to [FlagRule.FULL] exclusive: the first four bytes of the SHA-256 of
 * both, so that the same key always falls into the same bucket and two salts draw apart.
 *
 * Shared between the modules of Kortex; not meant for consumers.
 *
 * @param salt what the bucket is drawn with, such as the name of a flag or a config.
 * @param key what is drawn, such as an instance or a subject.
 * @return the bucket.
 * @since 1.0.0
 */
@DavilsInternal
public fun bucketOf(salt: String, key: String): Int {
    val digest = MessageDigest.getInstance("SHA-256")
    val hashed = digest.digest("$salt:$key".encodeToByteArray())
    val number = (0 until BUCKET_BYTES).fold(0L) { total, index ->
        total.shl(BITS) or (hashed[index].toInt() and BYTE_MASK).toLong()
    }
    return (number % FlagRule.FULL).toInt()
}
