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

package com.davils.kortex.network.enrollment

import com.davils.krypt.x509.Certificate

/**
 * The authorities a mesh trusts with their version, as an authority hands them out.
 *
 * Immutable.
 *
 * @property anchors the authorities the mesh trusts.
 * @property sequence their version; it grows with every change of them.
 * @since 1.0.0
 */
public class TrustAnchors(public val anchors: List<Certificate>, public val sequence: Long) {
    override fun toString(): String = "TrustAnchors(${anchors.size}, sequence=$sequence)"
}
