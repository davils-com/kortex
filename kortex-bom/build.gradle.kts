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
        api(project(":kortex-network"))
        api(project(":kortex-control-plane"))
        api(project(":kortex-agent"))
        api(project(":kortex-testing"))
        api(project(":kortex-addon:kortex-addon-filesystem"))
        api(project(":kortex-addon:kortex-addon-config"))
        api(project(":kortex-addon:kortex-addon-postgres"))
        api(project(":kortex-addon:kortex-addon-redis"))
        api(project(":kortex-addon:kortex-addon-job"))
        api(project(":kortex-addon:kortex-addon-auth:kortex-addon-auth-guard"))
        api(project(":kortex-addon:kortex-addon-auth:kortex-addon-auth-service"))
    }
}
