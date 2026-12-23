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
 * The core of Kortex: the entry point of a service on a host of Kaddon, its addons for the container, the logging, the
 * process and the feature flags, the extension points addons meet at, the configuration through sections of konfig and
 * the launch of a service from its command line.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.core {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive com.davils.kore.core;
    requires transitive com.davils.kaddon.core;
    requires transitive com.davils.knot.shutdown;
    requires transitive com.davils.knot.failure;
    requires transitive com.davils.konfig.core;
    requires transitive com.davils.konfig.store;
    requires com.davils.konfig.catalog;
    requires com.davils.katalog.local;
    requires transitive com.davils.katalog.core;
    requires transitive com.davils.konfetti.core;
    requires transitive com.davils.kollect.core;
    requires transitive com.davils.kore.kheck;
    requires transitive com.davils.kheck.core;
    requires transitive com.davils.kontext.core;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.krypt.spiffe;
    requires transitive com.davils.krypt.keystore;

    exports com.davils.kortex.core;
    exports com.davils.kortex.core.configuration;
    exports com.davils.kortex.core.coordination;
    exports com.davils.kortex.core.criticality;
    exports com.davils.kortex.core.deadline;
    exports com.davils.kortex.core.extension;
    exports com.davils.kortex.core.flags;
    exports com.davils.kortex.core.health;
    exports com.davils.kortex.core.kontext;
    exports com.davils.kortex.core.launch;
    exports com.davils.kortex.core.logging;
    exports com.davils.kortex.core.process;
    exports com.davils.kortex.core.trace;
    exports com.davils.kortex.core.tuning;
}
