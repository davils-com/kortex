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

import java.time.Duration

plugins {
    id("kortex.base")
}

kreate {
    assurance {
        standards {
            enabled = true
            reviewEvery = Duration.ofDays(365)

            inventory {
                includes.set(setOf("*.md", "kortex-*/src/**", "kortex-addon/*/src/**"))
            }

            rfc(9846) {
                note = "TLS 1.3: the version every public, mesh and bootstrap listener of kortex negotiates through " +
                    "krypt-tls."
            }
            rfc(6066) {
                note = "TLS extensions: the server name every TLS client of kortex sends."
            }
            rfc(7301) {
                note = "ALPN: the negotiation of h2 and http/1.1 on every TLS listener of kortex."
            }
            rfc(5280) {
                note = "X.509: the certificates the authority of kortex issues and the paths every listener validates."
            }
            rfc(7396) {
                note = "JSON merge patch: the configs of the control plane that change a section of a service while " +
                    "it runs, applied through konfig."
            }
            rfc(9110) {
                note = "HTTP semantics: the methods, status codes and headers of every API of kortex."
            }
            rfc(9113) {
                note = "HTTP/2: the protocol of the mesh and of public listeners that negotiate h2."
            }
            rfc(9457) {
                note = "Problem details: the error bodies every generated server of kortex answers with."
            }
            github("OAI/OpenAPI-Specification") {
                note = "OpenAPI 3.2: the documents every API of kortex is generated from with kapi."
            }
            github("spiffe/spiffe") {
                note = "SPIFFE: the identities of services in the mesh, carried in X.509-SVIDs and JWT-SVIDs."
            }
            unicode {
                note = "Untrusted names, keys, headers and texts are shown through SafeText of Kore."
            }
        }
    }
}
