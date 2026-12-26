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

plugins {
    id("kortex.fixture")
}

kreate {
    project {
        description = "The test harness of Kortex: a public key infrastructure in memory that issues SPIFFE " +
            "identities and TLS contexts, and etcd in memory and in Testcontainers, for the tests of the listeners, " +
            "clients, addons and the mesh. It is never published."
    }
}

dependencies {
    api(libs.krypt.authority)
    api(libs.krypt.keystore)
    api(libs.krypt.spiffe)
    api(libs.krypt.tls)
    api(libs.krypt.x509)
    api(libs.kotlinx.coroutines.core)
    api(libs.konnect.core)
    api(libs.testcontainers)
    api(project(":kortex-control-plane"))
    api(project(":kortex-core"))
    implementation(project(":kortex-network"))
    implementation(project(":kortex-testing"))
    api(libs.kvant.testing)
}
