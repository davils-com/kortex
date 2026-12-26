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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.StatementBuilder
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ID: String = "id"
private const val KIND: String = "kind"
private const val SUBJECT: String = "subject"
private const val ROLE: String = "role"
private const val STATE: String = "state"
private const val AT: String = "at"
private const val ROLES: String = "roles"
private const val COLUMNS: String =
    "a.id, a.subject_kind, a.subject, a.kind, a.state, a.role, a.unit, a.resource_type, a.resource, a.begins_at, " +
        "a.ends_at, a.reason, a.author, a.decider, a.created_at"
private const val OPEN: String = "a.state in ('pending', 'active') and (a.ends_at is null or a.ends_at > :at)"
private const val GROUPS: String =
    "select cast(m.group_id as text) from kortex_auth.members m where m.tenant = a.tenant " +
        "and cast(m.account as text) = :subject and :kind = 'user'"
private const val HELD: String =
    "((a.subject_kind = :kind and a.subject = :subject) or (a.subject_kind = 'group' and a.subject in ($GROUPS)))"

internal class Assignments(private val transaction: Transaction, private val owner: Uuid) {
    suspend fun heldBy(subject: Subject, at: Instant): List<Assignment> {
        val listed = statement(
            "select $COLUMNS from kortex_auth.assignments a where a.tenant = :tenant and $OPEN and $HELD order by a.id",
        ) {
            holder(subject)
            instant(name = AT, value = at)
        }
        return with(transaction) { query(listed, ::assignmentOf).bind() }
    }

    suspend fun page(subject: Subject?, role: String?, after: Uuid?, limit: Int): List<Assignment> {
        val listed = statement(
            "select $COLUMNS from kortex_auth.assignments a where a.tenant = :tenant and a.id > :after " +
                "and (cast(:kind as text) is null or (a.subject_kind = :kind and a.subject = :subject)) " +
                "and (cast(:role as text) is null or a.role = :role) order by a.id limit :limit",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = "after", value = after ?: Uuid.NIL)
            text(name = KIND, value = subject?.run { kind.stored })
            text(name = SUBJECT, value = subject?.id)
            text(name = ROLE, value = role)
            int(name = "limit", value = limit)
        }
        return with(transaction) { query(listed, ::assignmentOf).bind() }
    }

    suspend fun find(id: Uuid): Assignment? {
        val found = statement(
            "select $COLUMNS from kortex_auth.assignments a where a.tenant = :tenant and a.id = :id",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = id)
        }
        return with(transaction) { single(found, ::assignmentOf).bind() }
    }

    suspend fun add(assignment: Assignment) {
        val grant = assignment.grant
        val added = statement(
            "insert into kortex_auth.assignments (tenant, id, subject_kind, subject, kind, state, role, unit, " +
                "resource_type, resource, begins_at, ends_at, reason, author, created_at, updated_at) values " +
                "(:tenant, :id, :subjectKind, :subject, :kind, :state, :role, :unit, :type, :resource, :begin, :end, " +
                ":reason, :author, :at, :at)",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = assignment.id)
            text(name = "subjectKind", value = assignment.subject.kind.stored)
            text(name = SUBJECT, value = assignment.subject.id)
            text(name = KIND, value = assignment.kind.stored)
            text(name = STATE, value = assignment.state.stored)
            text(name = ROLE, value = grant.role)
            text(name = "unit", value = grant.unit)
            text(name = "type", value = grant.type)
            text(name = "resource", value = grant.resource)
            instant(name = "begin", value = grant.begin)
            instant(name = "end", value = grant.end)
            text(name = "reason", value = assignment.reason)
            text(name = "author", value = assignment.author)
            instant(name = AT, value = assignment.at)
        }
        with(transaction) { execute(added).bind() }
    }

    suspend fun decide(id: Uuid, state: AssignmentState, decider: String, at: Instant) {
        val decided = statement(
            "update kortex_auth.assignments set state = :state, decider = :decider, updated_at = :at " +
                "where tenant = :tenant and id = :id",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = id)
            text(name = STATE, value = state.stored)
            text(name = "decider", value = decider)
            instant(name = AT, value = at)
        }
        with(transaction) { execute(decided).bind() }
    }

    suspend fun isHeldInGroup(group: Uuid, roles: Set<String>, at: Instant): Boolean {
        val held = statement(
            "select from kortex_auth.assignments a where a.tenant = :tenant and $OPEN and a.role = any(:roles) and " +
                "((a.subject_kind = 'user' and a.subject in (select cast(m.account as text) from " +
                "kortex_auth.members m where m.tenant = a.tenant and m.group_id = :id)) or " +
                "(a.subject_kind = 'group' and a.subject in (select cast(o.group_id as text) from " +
                "kortex_auth.members m join kortex_auth.members o on o.tenant = m.tenant and o.account = m.account " +
                "where m.tenant = a.tenant and m.group_id = :id)) or " +
                "(a.subject_kind = 'group' and a.subject = cast(:id as text))) limit 1",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = group)
            texts(name = ROLES, value = roles.toList())
            instant(name = AT, value = at)
        }
        return with(transaction) { single(held) { }.bind() } != null
    }

    suspend fun isInUse(roles: Set<String>, at: Instant): Boolean {
        val used = statement(
            "select from kortex_auth.assignments a where a.tenant = :tenant and $OPEN and a.role = any(:roles) limit 1",
        ) {
            uuid(name = TENANT, value = owner)
            texts(name = ROLES, value = roles.toList())
            instant(name = AT, value = at)
        }
        return with(transaction) { single(used) { }.bind() } != null
    }

    suspend fun areExcluded(book: RoleBook, at: Instant): Boolean {
        val pairs = book.exclusions.withIndex().flatMap { (index, exclusion) ->
            book.names.flatMap { role ->
                val parts = book.partsOf(role).filter { part -> part in exclusion }
                parts.map { part -> Triple(first = role, second = "$index", third = part) }
            }
        }
        if (pairs.isEmpty()) return false
        val excluded = statement(
            "with parts as (select * from unnest(cast(:roles as text[]), cast(:sets as text[]), " +
                "cast(:parts as text[])) as p(role, exclusion, part)), " +
                "given as (select a.subject_kind, a.subject, p.exclusion, p.part from kortex_auth.assignments a " +
                "join parts p on p.role = a.role where a.tenant = :tenant and $OPEN), " +
                "held as (select subject_kind || ':' || subject as holder, exclusion, part from given union all " +
                "select 'user:' || m.account, g.exclusion, g.part from given g join kortex_auth.members m " +
                "on m.tenant = :tenant and cast(m.group_id as text) = g.subject where g.subject_kind = 'group') " +
                "select from held group by holder, exclusion having count(distinct part) > 1 limit 1",
        ) {
            uuid(name = TENANT, value = owner)
            texts(name = ROLES, value = pairs.map { (role) -> role })
            texts(name = "sets", value = pairs.map { (_, exclusion) -> exclusion })
            texts(name = "parts", value = pairs.map { (_, _, part) -> part })
            instant(name = AT, value = at)
        }
        return with(transaction) { single(excluded) { }.bind() } != null
    }

    suspend fun owners(except: Uuid? = null, exceptAccount: Uuid? = null): Int {
        val counted = statement(
            "select cast(count(*) as int) as owners from kortex_auth.assignments a join kortex_auth.accounts u " +
                "on u.tenant = a.tenant and cast(u.id as text) = a.subject and u.state = 'active' " +
                "where a.tenant = :tenant and a.subject_kind = 'user' and a.role = :role and a.state = 'active' " +
                "and a.kind = 'standing' and a.unit is null and a.resource_type is null " +
                "and a.ends_at is null and a.id is distinct from :id and u.id is distinct from :account",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = except)
            uuid(name = "account", value = exceptAccount)
            text(name = ROLE, value = PlatformRoles.OWNER)
        }
        return with(transaction) { single(counted) { row -> row["owners", SqlType.Int4] }.bind() } ?: 0
    }

    suspend fun isOwner(account: Uuid): Boolean {
        val owned = statement(
            "select from kortex_auth.assignments a where a.tenant = :tenant and a.subject_kind = 'user' " +
                "and a.subject = :subject and a.role = :role and a.state = 'active' and a.kind = 'standing' limit 1",
        ) {
            uuid(name = TENANT, value = owner)
            text(name = SUBJECT, value = "$account")
            text(name = ROLE, value = PlatformRoles.OWNER)
        }
        return with(transaction) { single(owned) { }.bind() } != null
    }

    suspend fun hadOwner(): Boolean {
        val had = statement(
            "select from kortex_auth.assignments a where a.tenant = :tenant and a.role = :role limit 1",
        ) {
            uuid(name = TENANT, value = owner)
            text(name = ROLE, value = PlatformRoles.OWNER)
        }
        return with(transaction) { single(had) { }.bind() } != null
    }

    private fun StatementBuilder.holder(subject: Subject) {
        uuid(name = TENANT, value = owner)
        text(name = KIND, value = subject.kind.stored)
        text(name = SUBJECT, value = subject.id)
    }

    private fun assignmentOf(row: Row): Assignment = Assignment(
        id = row[ID, SqlType.Uuid],
        subject = Subject(SubjectKind.of(row["subject_kind", SqlType.Text]), row[SUBJECT, SqlType.Text]),
        kind = AssignmentKind.of(row[KIND, SqlType.Text]),
        state = AssignmentState.of(row[STATE, SqlType.Text]),
        grant = AgentsRoleGrant(
            role = row[ROLE, SqlType.Text],
            unit = row.getOrNull("unit", SqlType.Text),
            type = row.getOrNull("resource_type", SqlType.Text),
            resource = row.getOrNull("resource", SqlType.Text),
            begin = row.getOrNull("begins_at", SqlType.Timestamptz),
            end = row.getOrNull("ends_at", SqlType.Timestamptz),
        ),
        reason = row["reason", SqlType.Text],
        author = row["author", SqlType.Text],
        decider = row.getOrNull("decider", SqlType.Text),
        at = row["created_at", SqlType.Timestamptz],
    )
}
