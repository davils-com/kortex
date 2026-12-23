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

package com.davils.kortex.network.server

import com.davils.kore.core.annotation.DavilsInternal

/**
 * What a mesh listener adds to the principal of a caller about the certificate it connected with.
 *
 * The id of a principal names the service, so every instance of a service has the same one. The certificate tells the
 * instances apart, as each enrolls and renews with a key of its own.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object PeerCertificate {
    /**
     * The name of the attribute of the principal that holds the serial number of the certificate.
     *
     * @since 1.0.0
     */
    public const val SERIAL: String = "kortex.certificate.serial"
}
