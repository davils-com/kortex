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
 * The clients of Kortex: calls to other services on the mesh with mutual TLS or on the same host over IPC.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.client {
    requires transitive kotlin.stdlib;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.konnect.ipc.core;
    requires transitive com.davils.kapi.runtime.client;
    requires transitive com.davils.kapi.runtime.core;
    requires transitive io.ktor.client.core;
    requires com.davils.konnect.ipc.client;
    requires com.davils.kontinuity.core;
    requires com.davils.kontinuity.retry;
    requires com.davils.kontinuity.policy;
    requires com.davils.kontinuity.adaptive;
    requires io.ktor.client.java;
    requires java.net.http;
    requires io.ktor.utils;
    requires io.ktor.http;

    exports com.davils.kortex.client;
}
