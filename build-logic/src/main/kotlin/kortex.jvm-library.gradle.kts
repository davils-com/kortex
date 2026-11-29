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
    id("org.jetbrains.kotlin.jvm")
    id("kortex.base")
    id("kortex.dependency-locking")
    id("kortex.git-hooks")
    id("kortex.trivy")
    id("kortex.assurance")
    id("kortex.platform")
    id("kortex.testing")
    id("kortex.integration-testing")
    id("kortex.detekt")
    id("kortex.coverage")
    id("kortex.api-validation")
    id("kortex.docs")
    id("kortex.publish")
    id("kortex.archives")
    id("kortex.tool-classpaths")
}

kreate {
    assurance {
        advisories {
            configurations = setOf(
                "compileClasspath",
                "runtimeClasspath",
                "unitTestCompileClasspath",
                "unitTestRuntimeClasspath",
                "integrationTestCompileClasspath",
                "integrationTestRuntimeClasspath",
            )
        }
    }
}
