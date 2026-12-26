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

package com.davils.kortex.addon.authservice.internal.running

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.path.Path
import com.davils.kortex.addon.authservice.Limits
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.ByteString
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

private const val LINE_FEED: Byte = 10
private const val RETURN: Char = '\r'
private const val LONGEST_LINE: Int = 4_096
private const val FIRST_SIZE: Int = 1_024

internal class KnownPasswords private constructor(private val crypto: Crypto, private val marks: LongArray) {
    suspend fun isKnown(password: SecretText): Boolean {
        if (marks.isEmpty()) return false
        val lower = password.reveal { text -> text.concatToString() }.lowercase()
        return marks.binarySearch(markOf(crypto, lower)) >= 0
    }

    override fun toString(): String = "KnownPasswords(${marks.size})"

    private class Reading(private val crypto: Crypto) {
        private val line: ByteArrayOutputStream = ByteArrayOutputStream()
        private var marks: LongArray = LongArray(FIRST_SIZE)
        private var size: Int = 0

        suspend fun take(chunk: ByteString) {
            for (byte in chunk.toByteArray()) {
                if (byte == LINE_FEED) end()
                if (byte != LINE_FEED) line.write(byte.toInt())
                if (line.size() > LONGEST_LINE) refuse("has a line of more than $LONGEST_LINE bytes")
            }
        }

        suspend fun finish(): LongArray {
            end()
            val found = marks.copyOf(size)
            found.sort()
            return found
        }

        private suspend fun end() {
            val text = line.toString(Charsets.UTF_8).trimEnd(RETURN)
            line.reset()
            if (text.isEmpty()) return
            if (size == Limits.MAX_KNOWN_PASSWORDS) refuse("has more than ${Limits.MAX_KNOWN_PASSWORDS} lines")
            if (size == marks.size) marks = marks.copyOf(size * 2)
            marks[size] = markOf(crypto, text.lowercase())
            size += 1
        }
    }

    companion object {
        fun none(crypto: Crypto): KnownPasswords = KnownPasswords(crypto, LongArray(0))

        suspend fun read(crypto: Crypto, files: FileSystem, path: String): KnownPasswords {
            val reading = Reading(crypto)
            files.read(Path.parse(path)).collect { chunk ->
                when (chunk) {
                    is FileResult.Success -> reading.take(chunk.value)
                    is FileResult.Failure -> refuse("cannot be read")
                }
            }
            return KnownPasswords(crypto, reading.finish())
        }

        private suspend fun markOf(crypto: Crypto, text: String): Long {
            val digest = crypto.digests.digest(ByteString(text.encodeToByteArray()), DigestAlgorithm.Sha256)
            return ByteBuffer.wrap(digest.toByteArray()).getLong()
        }

        private fun refuse(reason: String): Nothing = throw StartRefusedException("The list of known passwords $reason")
    }
}
