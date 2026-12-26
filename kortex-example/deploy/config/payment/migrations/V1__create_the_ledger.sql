--
-- Copyright 2026 Davils
--
-- Licensed under the Apache License, Version 2.0 (the "License");
-- you may not use this file except in compliance with the License.
-- You may obtain a copy of the License at
--
--     http://www.apache.org/licenses/LICENSE-2.0
--
-- Unless required by applicable law or agreed to in writing, software
-- distributed under the License is distributed on an "AS IS" BASIS,
-- WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
-- See the License for the specific language governing permissions and
-- limitations under the License.
--
create table booking (
    key text primary key check (char_length(key) between 1 and 200),
    entry uuid not null unique default uuidv7(),
    amount bigint not null check (amount > 0),
    currency text not null check (currency ~ '^[A-Z]{3}$'),
    debtor text not null,
    creditor text not null,
    booked_at timestamptz not null default now(),
    closed_with timestamptz
);

create index booking_open on booking (key) where closed_with is null;

create table closing (
    due timestamptz primary key,
    payments bigint not null,
    closed_at timestamptz not null default now()
);

grant select, insert on booking, closing to payment;
grant update (closed_with) on booking to payment;
