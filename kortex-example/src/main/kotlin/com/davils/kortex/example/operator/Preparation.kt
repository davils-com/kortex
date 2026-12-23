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

package com.davils.kortex.example.operator

import com.davils.katalog.files.Disk
import com.davils.katalog.files.ensureExists
import com.davils.katalog.files.exists
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.launch.launch
import com.davils.kortex.example.CONTROL_PLANE
import com.davils.kortex.example.OPERATOR
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.controlplane.AUTHORITY_CERTIFICATE
import com.davils.kortex.example.controlplane.AUTHORITY_KEY
import com.davils.kortex.example.release
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.name.GeneralName

internal const val ETCD_ROOT: String = "root"
private const val ETCD_AUTHORITY: String = "etcd-ca.pem"
private const val LOOPBACK: String = "localhost"

internal suspend fun prepare(options: List<String>): RoleExit {
    val notes = Notes()
    val exit = launch(options) {
        name = OPERATOR
        version = release
        sections(OperatorSection)
        kortex { settings ->
            val plan = planOf(settings)
            val crypto = settings.materials.crypto
            kaddon {
                install(
                    errand(notes, needs = { serviceExtensions() }) {
                        val preparation = Preparation(
                            crypto = crypto,
                            disk = Disk(dispatcher),
                            plan = plan,
                            notes = notes,
                        )
                        preparation.run()
                    },
                )
            }
        }
    }
    return notes.exit(exit)
}

internal class Preparation(
    private val crypto: Crypto,
    private val disk: Disk,
    private val plan: OperatorModel,
    private val notes: Notes,
) {
    private val root = disk.directory(plan.material)
    private val data = disk.directory(plan.data)
    private val material: Material = Material(crypto = crypto, root = root)

    suspend fun run() {
        val isPrepared = root.file("$OPERATOR/$AUTHORITY_CERTIFICATE").exists()
        if (isPrepared) return notes.note("the material exists and stays as it is")
        members()
        mesh()
        notes.note("prepared ${plan.members.size} members of etcd and ${plan.fleets.size} fleets")
    }

    override fun toString(): String = "Preparation($plan)"

    private suspend fun members() {
        val etcd = Root.create(crypto = crypto, name = "kortex example etcd")
        plan.members.forEach { member ->
            val hosts = listOf(GeneralName.Dns(member), GeneralName.Dns(LOOPBACK))
            val issued = etcd.issue(name = member, profile = CertificateProfile.Mtls, hosts = hosts)
            material.certificate("$member/$ETCD_AUTHORITY", etcd.certificate)
            written(directory = member, name = "member", issued = issued)
            data.directory(member).ensureExists { ownerOnly() }
        }
        users(etcd)
    }

    private suspend fun users(etcd: Root) {
        mapOf(OPERATOR to ETCD_ROOT, CONTROL_PLANE to CONTROL_PLANE).forEach { (directory, user) ->
            val issued = etcd.issue(name = user, profile = CertificateProfile.TlsClient, hosts = emptyList())
            material.certificate("$directory/$ETCD_AUTHORITY", etcd.certificate)
            written(directory = directory, name = "etcd", issued = issued)
        }
    }

    private suspend fun mesh() {
        val mesh = Root.create(crypto = crypto, name = "kortex example mesh")
        val instances = plan.fleets.values.flatMap(FleetPlan::instances)
        instances.forEach { instance -> material.certificate("$instance/$AUTHORITY_CERTIFICATE", mesh.certificate) }
        listOf(CONTROL_PLANE, OPERATOR).forEach { directory ->
            material.key("$directory/$AUTHORITY_KEY", mesh.key)
            material.certificate("$directory/$AUTHORITY_CERTIFICATE", mesh.certificate)
        }
    }

    private suspend fun written(directory: String, name: String, issued: Issued) {
        material.certificate("$directory/$name.pem", issued.certificate)
        material.key("$directory/$name-key.pem", issued.key)
    }
}
