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

package com.davils.kortex.core.launch.internal

import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.arguments.Parameters
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.validation.violation.Severity

internal class LaunchParameters : Parameters(environmentPrefix = PREFIX, sensitiveOnCommandLine = Severity.Error) {
    val configs: List<String> by multiple("--config", "-c") {
        describedAs("A directory with application.yaml; later directories override earlier ones")
        split(",")
    }

    val profiles: List<String> by multiple("--profile", "-p") {
        describedAs("An active profile, such as production or mock; read from application.<profile>.yaml")
        split(",")
        validate { name -> if (!PROFILE.matches(name)) fail("must be a lower-case kebab name, such as staging") }
    }

    val overrides: List<String> by multiple("--set") {
        describedAs("Overrides a value, such as --set etcd/timeouts/call=5s")
        noEnv()
    }

    val secrets: String? by optional("--secrets") {
        describedAs("The directory of secret files and key material, readable by the owner only")
    }

    val isChecking: Boolean by flag("--check") {
        describedAs("Reads, validates and prepares the configuration, then ends without starting")
        noEnv()
    }

    val isPrinting: Boolean by flag("--print-config") {
        describedAs("Shows the effective configuration with every secret masked, then ends")
        noEnv()
    }

    val explained: String? by optional("--explain") {
        describedAs("Shows where the value of a pointer such as etcd/timeouts/call comes from, then ends")
        noEnv()
    }

    val schema: String? by optional("--schema") {
        describedAs("Writes the schema and the documentation of every section into a directory, then ends")
        noEnv()
    }

    val isVersion: Boolean by flag("--version") {
        describedAs("Shows the name and the version of the application, then ends")
        noEnv()
    }

    val isHelp: Boolean by flag("--help", "-h") {
        describedAs("Shows this help, then ends")
        noEnv()
    }

    companion object {
        const val PREFIX: String = "KORTEX"
        private val PROFILE: NameRule = nameRule {
            maxLength = ConfigurationLimits.MAX_NAME_LENGTH
            example = "staging"
        }
    }
}
