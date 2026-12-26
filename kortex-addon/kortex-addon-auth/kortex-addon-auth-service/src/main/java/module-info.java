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
 * The addon Auth of Kortex.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kortex.addon.authservice {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive com.davils.kortex.core;
    requires transitive com.davils.kortex.network;
    requires transitive com.davils.kortex.addon.authguard;
    requires transitive com.davils.kortex.addon.job;
    requires transitive com.davils.kortex.addon.postgres;
    requires transitive com.davils.krypt.keyset;
    requires com.davils.konnect.internetprotocol;
    requires com.davils.kourier.smtp;
    requires com.davils.krypt.cose;
    requires kotlinx.serialization.core;
    requires kotlinx.serialization.json;

    exports com.davils.kortex.addon.authservice;
    exports com.davils.kortex.addon.authservice.api.client;
    exports com.davils.kortex.addon.authservice.api.model;
    exports com.davils.kortex.addon.authservice.api.operation;
    exports com.davils.kortex.addon.authservice.api.server;
    exports com.davils.kortex.addon.authservice.api.admin.client;
    exports com.davils.kortex.addon.authservice.api.admin.model;
    exports com.davils.kortex.addon.authservice.api.admin.operation;
    exports com.davils.kortex.addon.authservice.api.admin.server;
    exports com.davils.kortex.addon.authservice.api.oauth.model;
    exports com.davils.kortex.addon.authservice.api.oauth.operation;
    exports com.davils.kortex.addon.authservice.api.oauth.server;
}
