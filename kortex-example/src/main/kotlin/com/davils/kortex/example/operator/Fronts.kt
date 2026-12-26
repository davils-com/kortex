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

import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.ensureExists
import com.davils.kortex.example.AUTH
import com.davils.kortex.example.OPERATOR
import com.davils.kortex.example.PAYMENT
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.RandomSource
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.name.GeneralName

private const val LOGIN: String = "login.example.internal"
private const val KEY_BYTES: Int = 32
private val hosts: List<GeneralName> =
    listOf(LOGIN, "payment.example.internal", "localhost").map { host -> GeneralName.Dns(host) }

internal class Fronts(private val crypto: Crypto, private val material: Material, private val data: DiskDirectory) {
    suspend fun prepare(fleets: Map<String, FleetPlan>) {
        val root = Root.create(crypto = crypto, name = "kortex example pages")
        val auths = fleets[AUTH]?.instances.orEmpty()
        val payments = fleets[PAYMENT]?.instances.orEmpty()
        (auths + payments).forEach { instance ->
            val issued = root.issue(name = LOGIN, profile = CertificateProfile.TlsServer, hosts = hosts)
            material.issued(directory = instance, name = "pages", issued = issued)
        }
        material.certificate("$OPERATOR/pages-ca.pem", root.certificate)
        val keys = mapOf("keys" to "k1 ${key()}", "index" to "i1 ${key()}", "owner" to key())
        auths.forEach { instance ->
            keys.forEach { (name, text) -> material.text(path = "$instance/auth/$name", text = text) }
        }
        material.text(path = "$OPERATOR/auth/owner", text = keys.getValue("owner"))
        data.directory("people").ensureExists { ownerOnly() }
    }

    override fun toString(): String = "Fronts"

    private fun key(): String =
        Base64.encode(bytes = RandomSource.Secure.bytes(KEY_BYTES), alphabet = Base64Alphabet.Url, padding = false)
}
