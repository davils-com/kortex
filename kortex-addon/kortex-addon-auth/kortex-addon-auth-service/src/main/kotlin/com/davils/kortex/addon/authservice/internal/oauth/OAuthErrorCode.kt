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

package com.davils.kortex.addon.authservice.internal.oauth

internal enum class OAuthErrorCode(val code: String) {
    InvalidRequest("invalid_request"),
    InvalidClient("invalid_client"),
    InvalidGrant("invalid_grant"),
    InvalidScope("invalid_scope"),
    InvalidTarget("invalid_target"),
    UnauthorizedClient("unauthorized_client"),
    UnsupportedGrantType("unsupported_grant_type"),
    UnsupportedResponseType("unsupported_response_type"),
    UnsupportedTokenType("unsupported_token_type"),
    RequestNotSupported("request_not_supported"),
    AccessDenied("access_denied"),
    LoginRequired("login_required"),
    ConsentRequired("consent_required"),
    InteractionRequired("interaction_required"),
    TemporarilyUnavailable("temporarily_unavailable"),
}
