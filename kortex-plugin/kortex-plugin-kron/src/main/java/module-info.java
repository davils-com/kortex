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
 * The plugin of kron for services of Kortex.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.plugin.kron {
    requires transitive kotlin.stdlib;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.kortex.configuration;
    requires transitive com.davils.kron.core;
    requires transitive kotlinx.datetime;
    requires com.davils.kron.knot;
    requires kotlinx.serialization.json;

    exports com.davils.kortex.plugin.kron;
}
