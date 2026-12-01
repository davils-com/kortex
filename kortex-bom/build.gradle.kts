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
    id("kortex.bom")
}

kreate {
    project {
        description = "The bill of materials of Kortex: one version for every published Kortex module."
    }
}

dependencies {
    constraints {
        api(project(":kortex-core"))
        api(project(":kortex-server"))
        api(project(":kortex-client"))
        api(project(":kortex-etcd"))
        api(project(":kortex-configuration"))
        api(project(":kortex-kontext"))
        api(project(":kortex-application"))
        api(project(":kortex-authority"))
        api(project(":kortex-control-plane"))
        api(project(":kortex-agent"))
        api(project(":kortex-testing"))
        api(project(":kortex-plugin-postgres"))
        api(project(":kortex-plugin-redis"))
        api(project(":kortex-plugin-kheck"))
        api(project(":kortex-plugin-kron"))
    }
}
