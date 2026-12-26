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

package com.davils.kortex.network.server.internal.failure

import com.davils.kore.core.failure.attempted
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.util.AttributeKey
import io.ktor.utils.io.ByteWriteChannel

internal class WatchedContent(
    private val content: OutgoingContent.WriteChannelContent,
    private val signals: FailureSignals,
) : OutgoingContent.WriteChannelContent() {
    override val contentType: ContentType? get() = content.contentType

    override val contentLength: Long? get() = content.contentLength

    override val status: HttpStatusCode? get() = content.status

    override val headers: Headers get() = content.headers

    override fun <T : Any> getProperty(key: AttributeKey<T>): T? = content.getProperty(key)

    override fun <T : Any> setProperty(key: AttributeKey<T>, value: T?) {
        content.setProperty(key, value)
    }

    override fun trailers(): Headers? = content.trailers()

    override suspend fun writeTo(channel: ByteWriteChannel) {
        val failure = attempted { content.writeTo(channel) }.exceptionOrNull() ?: return
        if (!channel.isClosedForWrite) signals.failed(failure)
        throw failure
    }
}
