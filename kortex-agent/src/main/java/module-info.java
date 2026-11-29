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
 * The agent of Kortex.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.agent {
    requires transitive kotlin.stdlib;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.kortex.server;
    requires transitive com.davils.kortex.client;
    requires transitive com.davils.kortex.authority;
    requires transitive com.davils.kortex.controlplane;
    requires transitive com.davils.krypt.core;
    requires transitive com.davils.krypt.primitive;
    requires transitive com.davils.krypt.keystore;
    requires transitive com.davils.krypt.spiffe;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.kapi.runtime.client;
    requires transitive kotlinx.coroutines.core;

    exports com.davils.kortex.agent;
}
