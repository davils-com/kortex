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
 * pipeline plugins read from, the coordinated shutdown, trace context and deadlines.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.core {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive com.davils.kore.core;
    requires transitive com.davils.knot.shutdown;
    requires transitive com.davils.konfetti.core;
    requires transitive com.davils.kollect.core;

    exports com.davils.kortex.core;
    exports com.davils.kortex.core.coordination;
    exports com.davils.kortex.core.deadline;
    exports com.davils.kortex.core.health;
    exports com.davils.kortex.core.plugin;
    exports com.davils.kortex.core.trace;
}
