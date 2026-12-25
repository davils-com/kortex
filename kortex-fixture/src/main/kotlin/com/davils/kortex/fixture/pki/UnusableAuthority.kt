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

package com.davils.kortex.fixture.pki

public object UnusableAuthority {
    public const val TRUST_DOMAIN: String = "cell-b.test"

    public val root: String = listOf(
        "-----BEGIN CERTIFICATE-----",
        "MIIBiTCCAS6gAwIBAgIULrY7+oxmgE8vHuzmp8PZJs6ziygwCgYIKoZIzj0EAwIw",
        "ITEfMB0GA1UEAwwWa29ydGV4LXRlc3QtZmVkZXJhdGlvbjAgFw0yNjEyMjQyMjIx",
        "MDdaGA8yMTI2MTEzMDIyMjEwN1owITEfMB0GA1UEAwwWa29ydGV4LXRlc3QtZmVk",
        "ZXJhdGlvbjBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABEzEZYNyeKyd0tz6nDBA",
        "EkYQObTxWZIR01wNaBwnIJu8rFMJyXp9CH4MZCPcrPjFo8/liIEpUbrWovhEzrUI",
        "OdyjQjBAMB0GA1UdDgQWBBSEfZTJxHY0vAhi0Y4Wf4GQ70mD4TAPBgNVHRMBAf8E",
        "BTADAQH/MA4GA1UdDwEB/wQEAwIBBjAKBggqhkjOPQQDAgNJADBGAiEA4rVxDGMO",
        "6z2c2QOOuQ7yhIX5usSWomlx7SmX+DhcPksCIQD40o1PNjdNAY9FWvxGbv8IeGqL",
        "bjwpWuh3FgAuzLEN3Q==",
        "-----END CERTIFICATE-----",
    ).joinToString("\n")

    public val brainpool: String = listOf(
        "-----BEGIN CERTIFICATE-----",
        "MIIBwzCCAWmgAwIBAgIUIWKKbm+Awhchj5iglRhAsuJGiPAwCgYIKoZIzj0EAwIw",
        "ITEfMB0GA1UEAwwWa29ydGV4LXRlc3QtZmVkZXJhdGlvbjAgFw0yNjEyMjQyMjIx",
        "MDdaGA8yMTI2MTEzMDIyMjEwN1owFjEUMBIGA1UEAwwLY2VsbC1iLnRlc3QwWjAU",
        "BgcqhkjOPQIBBgkrJAMDAggBAQcDQgAEBE/3BP7jd87ZhtY/fWtgUNE4/yW9632u",
        "UUti/un+qkyVetjl/JT4Abl+DXnnUF+mO4KBzRHjAq9J1K/5CNPxuaOBhjCBgzAS",
        "BgNVHRMBAf8ECDAGAQH/AgEAMA4GA1UdDwEB/wQEAwIBBjAdBgNVHR4BAf8EEzAR",
        "oA8wDYYLY2VsbC1iLnRlc3QwHQYDVR0OBBYEFCEEMAZJCKx0s/ZnjRqlF/froFy9",
        "MB8GA1UdIwQYMBaAFIR9lMnEdjS8CGLRjhZ/gZDvSYPhMAoGCCqGSM49BAMCA0gA",
        "MEUCIFHLHeLcvgOIu/5kyQPEcm8zp3vc51RxG7kHY+7OpAk/AiEAwrToTjkE8cx/",
        "sgH5R3s2xgYdIgzGmBZAmLfAsy46kRA=",
        "-----END CERTIFICATE-----",
    ).joinToString("\n")
}
