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

package com.davils.kortex.application.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.getOrNull
import com.davils.konfig.catalog.CatalogBuilder
import com.davils.konfig.catalog.CatalogWriting
import com.davils.konfig.catalog.catalog
import com.davils.konfig.catalog.catalogTarget
import com.davils.konfig.catalog.previousCatalog
import com.davils.kortex.application.ApplicationConfiguration
import com.davils.kortex.core.configuration.Section

internal suspend fun writeSchemas(
    configuration: ApplicationConfiguration,
    fileSystem: FileSystem,
    findings: Findings,
): String {
    val catalog = catalog(configuration.name) { configuration.sections.forEach { section -> entryOf(section) } }
    val previous = fileSystem.previousCatalog(catalog, Layout.SCHEMA_ROOT).getOrNull()
    if (previous == null) {
        findings.error("--schema: the catalog of the directory cannot be read")
        return ""
    }
    val plan = catalog.plan(previous)
    plan.refused.forEach { refusal -> findings.error("--schema: $refusal") }
    plan.problems.forEach { problem -> findings.error("--schema: $problem") }
    val writing = plan.takeIf { found -> found.isAccepted }?.write(fileSystem.catalogTarget(Layout.SCHEMA_ROOT))
    return when (writing) {
        is CatalogWriting.Written -> writing.paths.joinToString(separator = "\n", postfix = "\n")
        is CatalogWriting.Failed -> "".also { findings.error("--schema: $writing") }
        CatalogWriting.Refused, null -> "".also { findings.error("--schema: the catalog refuses the new versions") }
    }
}

private fun <M> CatalogBuilder.entryOf(section: Section<M, *>) {
    entry(section.definition)
}
