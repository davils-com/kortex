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
 * The kernel of Kortex: the service, its identity and lifecycle, plugins with dependencies and contributions, the
 * pipeline plugins read from, the coordinated shutdown, trace context and deadlines, the configuration of services
 * through sections of Knot, the container of kontext and the logging of the events of a service through kheck.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.core {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive com.davils.kore.core;
    requires transitive com.davils.knot.shutdown;
    requires transitive com.davils.knot.failure;
    requires transitive com.davils.konfig.core;
    requires transitive com.davils.katalog.core;
    requires transitive com.davils.konfetti.core;
    requires transitive com.davils.kollect.core;
    requires transitive com.davils.kore.kheck;
    requires transitive com.davils.kontext.core;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.krypt.spiffe;
    requires transitive com.davils.krypt.keystore;

    exports com.davils.kortex.core;
    exports com.davils.kortex.core.configuration;
    exports com.davils.kortex.core.coordination;
    exports com.davils.kortex.core.criticality;
    exports com.davils.kortex.core.deadline;
    exports com.davils.kortex.core.flags;
    exports com.davils.kortex.core.health;
    exports com.davils.kortex.core.kheck;
    exports com.davils.kortex.core.kontext;
    exports com.davils.kortex.core.plugin;
    exports com.davils.kortex.core.trace;
    exports com.davils.kortex.core.tuning;
}
