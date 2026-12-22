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

/**
 * The listeners of Kortex: public, mesh, IPC and bootstrap listeners on Ktor, TLS 1.3 through krypt terminated in
 * Netty, and the standard plugins every service carries.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.server {
    requires transitive kotlin.stdlib;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.krypt.tls;
    requires transitive io.ktor.server.core;
    requires transitive io.ktor.server.netty;
    requires transitive com.davils.kapi.runtime.server;
    requires transitive com.davils.kapi.runtime.core;
    requires transitive kotlinx.serialization.core;
    requires transitive kotlinx.io.bytestring;
    requires transitive com.davils.konnect.ipc.core;
    requires transitive com.davils.konnect.ipc.server;
    requires com.davils.kapi.runtime.server.tls;
    requires com.davils.kapi.runtime.server.ipc;
    requires com.davils.krypt.spiffe;
    requires com.davils.kollect.exposition;
    requires com.davils.kontinuity.adaptive;
    requires com.davils.kontinuity.core;
    requires com.davils.krypt.x509;
    requires io.ktor.utils;
    requires org.slf4j;
    requires io.netty.codec.http2;
    requires io.netty.handler;
    requires io.netty.transport;

    exports com.davils.kortex.server;
    exports com.davils.kortex.server.standard;
    exports com.davils.kortex.server.system.model;
    exports com.davils.kortex.server.system.operation;
    exports com.davils.kortex.server.system.server;
}
