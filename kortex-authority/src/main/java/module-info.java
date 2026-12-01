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
 * The authority of Kortex.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.authority {
    requires transitive kotlin.stdlib;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.kortex.server;
    requires transitive com.davils.kortex.client;
    requires transitive com.davils.kortex.etcd;
    requires com.davils.kvant.concurrency;
    requires transitive com.davils.krypt.core;
    requires transitive com.davils.krypt.primitive;
    requires transitive com.davils.krypt.x509;
    requires transitive com.davils.krypt.authority;
    requires transitive com.davils.krypt.keystore;
    requires transitive com.davils.krypt.spiffe;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.kapi.runtime.server;
    requires transitive com.davils.kapi.runtime.client;
    requires transitive com.davils.kapi.runtime.core;
    requires transitive kotlinx.io.bytestring;
    requires transitive kotlinx.coroutines.core;
    requires kotlinx.serialization.core;
    requires kotlinx.serialization.cbor;
    requires io.ktor.server.core;
    requires io.ktor.utils;
    requires io.ktor.client.core;
    requires io.ktor.client.java;
    requires java.net.http;

    exports com.davils.kortex.authority;
    exports com.davils.kortex.authority.api.client;
    exports com.davils.kortex.authority.api.model;
    exports com.davils.kortex.authority.api.operation;
    exports com.davils.kortex.authority.api.server;
}
