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

@file:Suppress("UnstableApiUsage")

import com.davils.kreate.assurance.ReportFormat
import com.davils.kreate.assurance.Severity
import java.time.Duration

plugins {
    id("kortex.base")
}

val isRoot: Boolean = path == ":"

kreate {
    assurance {
        enabled = true
        runOnCheck = true
        reportOnly = false
        failOn = Severity.UNKNOWN
        minSeverity = Severity.UNKNOWN
        forbidIgnoreOf = setOf(Severity.CRITICAL)
        internalGroups = setOf("com.davils")
        maxAdvisoryAge = Duration.ofDays(1)
        reuseVerdictFor = Duration.ofHours(1)

        ignore("LOW_SCORECARD") {
            reason = "JetBrains' nullability annotations, which kotlinx-coroutines brings along, carry no runtime code."
            module = "org.jetbrains:annotations"
            expires = "2027-05-16"
        }

        ignore("LOW_SCORECARD") {
            reason = "Annotations of the Checker Framework that the PostgreSQL JDBC driver of kostgres brings along; " +
                "they carry no runtime code."
            module = "org.checkerframework:checker-qual"
            expires = "2027-05-28"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-11-28. The score of netty-common comes from NetUtil, which " +
                "reads the backlog limit of the operating system when it loads, from NativeLibraryUtil, the raw " +
                "sockets of the old blocking transport and addresses in its texts. kortex-server excludes every " +
                "native transport, so Netty runs on NIO and loads no native library, and never uses the blocking " +
                "transport; the read of the backlog limit is Netty's own and the one access to the system Kortex " +
                "accepts through it."
            module = "io.netty:netty-common"
            expires = "2027-05-28"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-11-28. The score of netty-handler comes from the generator " +
                "of self-signed certificates that runs keytool and from addresses in its texts. Kortex terminates " +
                "TLS only with an SSLEngine of krypt and never calls the generator."
            module = "io.netty:netty-handler"
            expires = "2027-05-28"
        }

        baseline {
            maxSeverity = Severity.LOW
            failOnStale = true
        }

        advisories {
            enabled = true
        }

        inspection {
            enabled = true
            failOnRisk = true
        }

        trust {
            enabled = true
            includeBuildscript = true
        }

        confusion {
            enabled = true
            includeBuildscript = true
        }

        dependencyPolicy {
            enabled = true
            forbidDynamicVersions = true
            forbidChangingVersions = true
            requireLocking = true
            requireVerification = true
            allowedRepositoryHosts = setOf("repo.maven.apache.org", "plugins.gradle.org", "repo.davils.com")
            checkOutdated = true
            maxMajorBehind = 0
        }

        workspace {
            enabled = true
            alignVersions = true
        }

        aggregate {
            enabled = isRoot
            members = setOf(
                ":",
            )
        }

        reports {
            formats = ReportFormat.entries.toSet()
            ingestQuality = true
        }
    }
}
