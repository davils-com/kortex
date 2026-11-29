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

package com.davils.kortex.store

/**
 * Why the store refused or ended a call. Every failure is a value; none carries a key or a value.
 *
 * @since 1.0.0
 */
public sealed interface StoreFailure {
    /**
     * The revision asked for was compacted away.
     *
     * @property compacted the revision up to which the history was compacted.
     * @since 1.0.0
     */
    public class Compacted(public val compacted: Revision) : StoreFailure {
        override fun equals(other: Any?): Boolean = other is Compacted && other.compacted == compacted

        override fun hashCode(): Int = compacted.hashCode()

        override fun toString(): String = "Compacted(${compacted.value})"
    }

    /**
     * The revision asked for does not exist yet.
     *
     * @property current the newest revision.
     * @since 1.0.0
     */
    public class FutureRevision(public val current: Revision) : StoreFailure {
        override fun equals(other: Any?): Boolean = other is FutureRevision && other.current == current

        override fun hashCode(): Int = current.hashCode()

        override fun toString(): String = "FutureRevision(${current.value})"
    }

    /**
     * A transaction writes one key twice.
     *
     * @since 1.0.0
     */
    public object DuplicateKey : StoreFailure {
        override fun toString(): String = "DuplicateKey"
    }

    /**
     * The lease does not exist, or no longer.
     *
     * @property lease the lease.
     * @since 1.0.0
     */
    public class LeaseNotFound(public val lease: LeaseId) : StoreFailure {
        override fun equals(other: Any?): Boolean = other is LeaseNotFound && other.lease == lease

        override fun hashCode(): Int = lease.hashCode()

        override fun toString(): String = "LeaseNotFound(${lease.value})"
    }

    /**
     * The time to live of a lease is out of its range.
     *
     * @since 1.0.0
     */
    public object InvalidTtl : StoreFailure {
        override fun toString(): String = "InvalidTtl"
    }

    /**
     * The store holds as many leases as it may.
     *
     * @property limit the most leases.
     * @since 1.0.0
     */
    public class TooManyLeases(public val limit: Int) : StoreFailure {
        override fun equals(other: Any?): Boolean = other is TooManyLeases && other.limit == limit

        override fun hashCode(): Int = limit

        override fun toString(): String = "TooManyLeases($limit)"
    }

    /**
     * The write would make the store keep more bytes than its quota; deletes and compactions still pass.
     *
     * @property used the bytes the store keeps.
     * @property quota the most bytes it may keep.
     * @since 1.0.0
     */
    public class QuotaExceeded(public val used: Long, public val quota: Long) : StoreFailure {
        private val fields: List<Any?> get() = listOf(used, quota)

        override fun equals(other: Any?): Boolean = other is QuotaExceeded && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "QuotaExceeded(used=$used, quota=$quota)"
    }

    /**
     * The caller may not do what it asked for.
     *
     * @since 1.0.0
     */
    public object PermissionDenied : StoreFailure {
        override fun toString(): String = "PermissionDenied"
    }

    /**
     * A watch read too slowly and fell behind by more than its buffer.
     *
     * @since 1.0.0
     */
    public object WatchOverflowed : StoreFailure {
        override fun toString(): String = "WatchOverflowed"
    }

    /**
     * The store holds as many watches as it may.
     *
     * @property limit the most watches.
     * @since 1.0.0
     */
    public class TooManyWatchers(public val limit: Int) : StoreFailure {
        override fun equals(other: Any?): Boolean = other is TooManyWatchers && other.limit == limit

        override fun hashCode(): Int = limit

        override fun toString(): String = "TooManyWatchers($limit)"
    }

    /**
     * The store was closed by the shutdown of its service.
     *
     * @since 1.0.0
     */
    public object Closed : StoreFailure {
        override fun toString(): String = "Closed"
    }

    /**
     * A replicated store could not take the call now, for example because its group has no leader or lost its
     * majority; the call never took effect, so it may be retried.
     *
     * @since 1.0.0
     */
    public object Unavailable : StoreFailure {
        override fun toString(): String = "Unavailable"
    }

    /**
     * A replicated store lost track of a write after it left this member: it may have taken effect or not. A caller
     * reads before it retries, unless the write does the same when it runs twice.
     *
     * @since 1.0.0
     */
    public object Indeterminate : StoreFailure {
        override fun toString(): String = "Indeterminate"
    }

    /**
     * A write of a replicated store does not fit into one entry of its log.
     *
     * @property limit the most bytes of a write.
     * @since 1.0.0
     */
    public class TooLarge(public val limit: Long) : StoreFailure {
        override fun equals(other: Any?): Boolean = other is TooLarge && other.limit == limit

        override fun hashCode(): Int = limit.hashCode()

        override fun toString(): String = "TooLarge($limit)"
    }
}
