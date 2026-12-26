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

package com.davils.kortex.addon.authguard.permission

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.addon.authguard.internal.running.OpenGuard
import com.davils.kortex.addon.authguard.internal.token.Callers

/**
 * Decides whether the caller of the current call may do something, by the roles the tenant gave them.
 *
 * An administrator changes roles and who has them while everything runs, and the change counts within seconds. The
 * decision itself needs no call to another service. A rule that forbids beats every rule that allows, and whatever
 * cannot be told, such as an amount the agent did not give, counts against the caller.
 *
 * ```kotlin
 * val decision = permissions.check("payment.refund", Resource("account", id, owner = holder)) {
 *     attribute("amount", amount)
 * }
 * if (!decision.isAllowed) return RefundResponse.Forbidden(...)
 * ```
 *
 * Thread-safe.
 *
 * @since 1.0.0
 */
public class Permissions internal constructor(private val opened: suspend () -> OpenGuard) {
    /**
     * Decides about one permission.
     *
     * @param permission the name, as the agent declared it.
     * @param resource what the call is about; required for a permission that declares one.
     * @param attributes tells the values the conditions compare.
     * @return the decision; [Decision.isAllowed] says whether the call may go on.
     * @since 1.0.0
     */
    public suspend fun check(
        permission: String,
        resource: Resource? = null,
        attributes: AttributesBuilder.() -> Unit = {},
    ): Decision {
        val told = AttributesBuilder().apply(attributes)
        return decided(permission, resource, told.assemble())
    }

    /**
     * Decides like [check], for a chain of outcomes.
     *
     * @param permission the name, as the agent declared it.
     * @param resource what the call is about; required for a permission that declares one.
     * @param attributes tells the values the conditions compare.
     * @return a success if the call may go on, and a failure with the same decision otherwise.
     * @since 1.0.0
     */
    public suspend fun require(
        permission: String,
        resource: Resource? = null,
        attributes: AttributesBuilder.() -> Unit = {},
    ): Outcome<Decision, Decision> {
        val decision = check(permission, resource, attributes)
        return Outcome.Success(decision).takeIf { decision.isAllowed } ?: Outcome.Failure(decision)
    }

    /**
     * Keeps what the caller may see of a list.
     *
     * @param T what the list holds.
     * @param permission the name, as the agent declared it.
     * @param items the list.
     * @param resourceOf names the resource of an item.
     * @return the items the permission covers, in the same order.
     * @since 1.0.0
     */
    public suspend fun <T> filter(permission: String, items: Iterable<T>, resourceOf: (T) -> Resource): List<T> =
        items.filter { item -> decided(permission, resourceOf(item), emptyMap()).isAllowed }

    private suspend fun decided(
        permission: String,
        resource: Resource?,
        attributes: Map<String, Attribute>,
    ): Decision {
        val principal = currentPrincipal()
        val caller = principal?.let(Callers::callerOf) ?: return Decision(permission, DecisionReason.Anonymous)
        val guard = opened()
        val decision = guard.judge.decide(
            permission = permission,
            caller = caller,
            address = Callers.addressOf(principal),
            resource = resource,
            attributes = attributes,
        )
        guard.verdicts.count(decision)
        return decision
    }

    /**
     * Shows nothing about a caller.
     *
     * @return the permissions as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Permissions"
}
