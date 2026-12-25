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

package com.davils.kortex.network.server.internal.tls

import com.davils.kollect.core.meterRegistry
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.Exposure
import com.davils.krypt.tls.TlsRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.netty.channel.embedded.EmbeddedChannel
import io.netty.handler.codec.http.DefaultHttpRequest
import io.netty.handler.codec.http.HttpHeaderNames
import io.netty.handler.codec.http.HttpMethod
import io.netty.handler.codec.http.HttpRequest
import io.netty.handler.codec.http.HttpServerCodec
import io.netty.handler.codec.http.HttpVersion
import java.util.concurrent.Executor
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val SETTINGS: String = "AAMAAABkAAQAAP__"
private const val SETTINGS_HEADER: String = "http2-settings"

private val direct: Executor = Executor { task -> task.run() }

private fun requestOf(upgrade: String): HttpRequest {
    val request = DefaultHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET, "/")
    request.headers().set(HttpHeaderNames.UPGRADE, upgrade)
    request.headers().set(SETTINGS_HEADER, SETTINGS)
    return request
}

private fun passed(message: Any): Any {
    val channel = EmbeddedChannel(NoCleartextUpgrade())
    channel.writeInbound(message)
    return checkNotNull(channel.readInbound<Any>()) { "The guard swallowed the message" }
}

class NoCleartextUpgradeTest : FunSpec({
    context("a request on a listener with TLS") {
        test("loses the settings of HTTP/2 and an upgrade to h2c, and keeps every other upgrade") {
            val cleartext = passed(requestOf("h2c")) as HttpRequest
            cleartext.headers().contains(HttpHeaderNames.UPGRADE) shouldBe false
            cleartext.headers().contains(SETTINGS_HEADER) shouldBe false
            val listed = passed(requestOf("foo, H2C")) as HttpRequest
            listed.headers().contains(HttpHeaderNames.UPGRADE) shouldBe false
            val socket = passed(requestOf("websocket")) as HttpRequest
            socket.headers().get(HttpHeaderNames.UPGRADE) shouldBe "websocket"
            socket.headers().contains(SETTINGS_HEADER) shouldBe false
            val plain = DefaultHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET, "/")
            (passed(plain) as HttpRequest).headers().contains(HttpHeaderNames.UPGRADE) shouldBe false
            passed("bytes") shouldBe "bytes"
        }

        test("is guarded right behind the codec of HTTP/1.1, and not at all without one") {
            val pki = TestPki.create()
            val context = pki.context(role = TlsRole.Server, identity = pki.server())
            val channel = SecureChannel(
                context = context,
                executor = direct,
                handshakeTimeout = 1.seconds,
                signals = HandshakeSignals(
                    exposure = Exposure.Public,
                    events = null,
                    meters = meterRegistry(),
                    timeSource = TestTimeSource(),
                ),
            )
            val coded = EmbeddedChannel().pipeline()
            coded.addLast("codec", HttpServerCodec())
            channel.install(coded)
            coded.names().contains(SecureChannel.UPGRADE_HANDLER_NAME) shouldBe true
            val bare = EmbeddedChannel().pipeline()
            channel.install(bare)
            bare.names().contains(SecureChannel.UPGRADE_HANDLER_NAME) shouldBe false
        }
    }
})
