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

package com.davils.kortex.network.client.internal

import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.util.AttributeKey
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writer
import kotlinx.coroutines.CoroutineScope

private const val SMALL_BODY: Int = 65_536

internal class TransferredBody(
    private val content: OutgoingContent,
    private val transfer: Transfer,
    private val open: () -> ByteReadChannel,
) : OutgoingContent.ReadChannelContent() {
    override val contentType: ContentType? get() = content.contentType

    override val contentLength: Long? get() = content.contentLength

    override val status: HttpStatusCode? get() = content.status

    override val headers: Headers get() = content.headers

    override fun <T : Any> getProperty(key: AttributeKey<T>): T? = content.getProperty(key)

    override fun <T : Any> setProperty(key: AttributeKey<T>, value: T?) {
        content.setProperty(key, value)
    }

    override fun trailers(): Headers? = content.trailers()

    override fun readFrom(): ByteReadChannel = TransferredChannel(open(), transfer)

    companion object {
        fun of(content: OutgoingContent, transfer: Transfer, scope: CoroutineScope): OutgoingContent {
            val open = sourceOf(content, scope) ?: return content
            return TransferredBody(content = content, transfer = transfer, open = open)
        }

        private fun sourceOf(content: OutgoingContent, scope: CoroutineScope): (() -> ByteReadChannel)? =
            when (content) {
                is ByteArrayContent -> largeOf(content)
                is ReadChannelContent -> content::readFrom
                is WriteChannelContent -> writerOf(content, scope)
                is ContentWrapper -> sourceOf(content.delegate(), scope)
                is NoContent, is ProtocolUpgrade -> null
            }

        private fun writerOf(content: WriteChannelContent, scope: CoroutineScope): () -> ByteReadChannel = {
            val job = scope.writer { content.writeTo(channel) }
            job.channel
        }

        private fun largeOf(content: ByteArrayContent): (() -> ByteReadChannel)? {
            val bytes = content.bytes()
            return { ByteReadChannel(bytes) }.takeIf { bytes.size > SMALL_BODY }
        }
    }
}
