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
 * The control plane of Kortex.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.controlplane {
    requires transitive kotlin.stdlib;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.kortex.server;
    requires transitive com.davils.kortex.etcd;
    requires transitive com.davils.kortex.client;
    requires com.davils.kortex.authority;
    requires transitive com.davils.krypt.spiffe;
    requires transitive com.davils.kapi.runtime.server;
    requires transitive com.davils.kapi.runtime.client;
    requires transitive com.davils.kapi.runtime.core;
    requires transitive kotlinx.io.bytestring;
    requires transitive kotlinx.coroutines.core;
    requires kotlinx.serialization.core;
    requires kotlinx.serialization.json;
    requires com.davils.kvant.concurrency;
    requires com.davils.kvant.sync;
    requires kotlinx.collections.immutable;
    requires io.ktor.server.core;
    requires io.ktor.utils;

    exports com.davils.kortex.controlplane;
    exports com.davils.kortex.controlplane.api.client;
    exports com.davils.kortex.controlplane.api.model;
    exports com.davils.kortex.controlplane.api.operation;
    exports com.davils.kortex.controlplane.api.server;
}
