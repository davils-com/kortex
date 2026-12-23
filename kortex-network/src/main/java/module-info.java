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
 * Netty, and the standard addons every service carries.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.network {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive kotlinx.io.bytestring;
    requires transitive kotlinx.serialization.core;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.krypt.core;
    requires transitive com.davils.krypt.primitive;
    requires transitive com.davils.krypt.x509;
    requires transitive com.davils.krypt.keystore;
    requires transitive com.davils.krypt.spiffe;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.konnect.ipc.core;
    requires transitive com.davils.konnect.ipc.server;
    requires transitive com.davils.kapi.runtime.core;
    requires transitive com.davils.kapi.runtime.client;
    requires transitive com.davils.kapi.runtime.server;
    requires transitive io.ktor.client.core;
    requires transitive io.ktor.server.core;
    requires transitive io.ktor.server.netty;
    requires com.davils.kapi.runtime.server.tls;
    requires com.davils.kapi.runtime.server.ipc;
    requires com.davils.kollect.exposition;
    requires com.davils.konnect.ipc.client;
    requires com.davils.kontinuity.core;
    requires com.davils.kontinuity.retry;
    requires com.davils.kontinuity.policy;
    requires com.davils.kontinuity.adaptive;
    requires io.ktor.client.java;
    requires io.ktor.http;
    requires io.ktor.utils;
    requires io.netty.codec.http2;
    requires io.netty.handler;
    requires io.netty.transport;
    requires java.net.http;
    requires org.slf4j;

    exports com.davils.kortex.network.client;
    exports com.davils.kortex.network.enrollment;
    exports com.davils.kortex.network.enrollment.renewal;
    exports com.davils.kortex.network.server;
    exports com.davils.kortex.network.server.standard;
    exports com.davils.kortex.network.api.authority.client;
    exports com.davils.kortex.network.api.authority.model;
    exports com.davils.kortex.network.api.authority.operation;
    exports com.davils.kortex.network.api.authority.server;
    exports com.davils.kortex.network.api.controlplane.client;
    exports com.davils.kortex.network.api.controlplane.model;
    exports com.davils.kortex.network.api.controlplane.operation;
    exports com.davils.kortex.network.api.controlplane.server;
    exports com.davils.kortex.network.api.system.model;
    exports com.davils.kortex.network.api.system.operation;
    exports com.davils.kortex.network.api.system.server;
}
