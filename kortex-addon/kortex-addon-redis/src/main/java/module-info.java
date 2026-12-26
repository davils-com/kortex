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
 * The addon Redis of Kortex.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.addon.redis {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.kredis.cache;
    requires transitive com.davils.kredis.cluster;
    requires transitive com.davils.kredis.commands;
    requires transitive com.davils.kredis.core;
    requires transitive com.davils.kredis.patterns;
    requires transitive com.davils.kredis.probabilistic;
    requires transitive com.davils.kredis.pubsub;
    requires transitive com.davils.kredis.scripting;
    requires transitive com.davils.kredis.search;
    requires transitive com.davils.kredis.sentinel;
    requires transitive com.davils.kredis.serialization;
    requires transitive com.davils.kredis.timeseries;
    requires kotlinx.serialization.core;

    exports com.davils.kortex.addon.redis;
}
