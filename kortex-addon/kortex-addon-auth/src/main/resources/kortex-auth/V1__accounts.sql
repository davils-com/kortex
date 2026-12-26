create table kortex_auth.tenants (
    id uuid primary key,
    slug text not null unique check (slug ~ '^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$'),
    name text not null check (length(name) between 1 and 200 and name !~ '[[:cntrl:]]'),
    state text not null check (state in ('active', 'suspended')),
    settings jsonb not null default '{}',
    revision bigint not null default 1,
    created_at timestamptz not null
);

create table kortex_auth.accounts (
    tenant uuid not null references kortex_auth.tenants (id),
    id uuid not null,
    state text not null check (state in ('unverified', 'waiting', 'active', 'disabled')),
    version bigint not null default 1,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    primary key (tenant, id)
);

create index accounts_by_age on kortex_auth.accounts (tenant, state, created_at);

create table kortex_auth.identifiers (
    tenant uuid not null,
    account uuid not null,
    kind text not null check (kind in ('username', 'email', 'phone')),
    value text not null,
    lookup text not null,
    verified_at timestamptz,
    created_at timestamptz not null,
    primary key (tenant, account, kind, lookup),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create unique index identifiers_owned on kortex_auth.identifiers (tenant, kind, lookup)
    where kind = 'username' or verified_at is not null;

create table kortex_auth.attributes (
    tenant uuid not null,
    account uuid not null,
    name text not null,
    value jsonb,
    sealed bytea,
    digest bytea,
    updated_at timestamptz not null,
    primary key (tenant, account, name),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade,
    check ((value is null) <> (sealed is null))
);

create unique index attributes_unique on kortex_auth.attributes (tenant, name, digest) where digest is not null;

create table kortex_auth.passwords (
    tenant uuid not null,
    account uuid not null,
    hash text not null,
    pepper text not null,
    changed_at timestamptz not null,
    primary key (tenant, account),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create table kortex_auth.authenticators (
    tenant uuid not null,
    account uuid not null,
    id uuid not null,
    label text not null check (length(label) between 1 and 100),
    sealed bytea not null,
    digest text not null check (digest in ('sha1', 'sha256')),
    last_step bigint,
    created_at timestamptz not null,
    confirmed_at timestamptz,
    primary key (tenant, account, id),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create table kortex_auth.passkeys (
    tenant uuid not null,
    credential bytea not null check (length(credential) between 1 and 1023),
    account uuid not null,
    label text not null check (length(label) between 1 and 100),
    public_key bytea not null,
    counter bigint not null,
    is_backed_up boolean not null,
    created_at timestamptz not null,
    used_at timestamptz,
    primary key (tenant, credential),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create index passkeys_by_account on kortex_auth.passkeys (tenant, account);

create table kortex_auth.recovery_codes (
    tenant uuid not null,
    account uuid not null,
    digest bytea not null,
    pepper text not null,
    used_at timestamptz,
    primary key (tenant, account, digest),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create table kortex_auth.sessions (
    tenant uuid not null,
    id uuid not null,
    account uuid not null,
    digest bytea not null,
    assurance text not null,
    methods text[] not null,
    authenticated_at timestamptz not null,
    created_at timestamptz not null,
    seen_at timestamptz not null,
    idles_at timestamptz not null,
    expires_at timestamptz not null,
    ended_at timestamptz,
    device text,
    primary key (tenant, id),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create unique index sessions_by_digest on kortex_auth.sessions (tenant, digest);
create index sessions_by_account on kortex_auth.sessions (tenant, account);
create index sessions_by_expiry on kortex_auth.sessions (tenant, expires_at);

create table kortex_auth.devices (
    tenant uuid not null,
    account uuid not null,
    digest bytea not null,
    label text,
    created_at timestamptz not null,
    seen_at timestamptz not null,
    expires_at timestamptz not null,
    primary key (tenant, account, digest),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create index devices_by_expiry on kortex_auth.devices (tenant, expires_at);

create table kortex_auth.attempts (
    tenant uuid not null,
    digest bytea not null,
    account uuid,
    purpose text not null check (purpose in ('login', 'step-up', 'enroll-passkey')),
    methods text[] not null,
    challenge bytea not null,
    failures integer not null default 0,
    created_at timestamptz not null,
    expires_at timestamptz not null,
    primary key (tenant, digest),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create index attempts_by_account on kortex_auth.attempts (tenant, account);
create index attempts_by_expiry on kortex_auth.attempts (tenant, expires_at);

create table kortex_auth.tickets (
    tenant uuid not null,
    digest bytea not null,
    account uuid,
    purpose text not null check (purpose in ('verify', 'reset', 'invite', 'owner')),
    subject text,
    created_at timestamptz not null,
    expires_at timestamptz not null,
    primary key (tenant, digest),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create index tickets_by_expiry on kortex_auth.tickets (tenant, expires_at);
create index tickets_by_account on kortex_auth.tickets (tenant, account, purpose);

create table kortex_auth.throttles (
    tenant uuid not null references kortex_auth.tenants (id),
    scope text not null check (scope in ('account', 'network', 'message')),
    subject bytea not null,
    failures double precision not null,
    blocked_until timestamptz,
    updated_at timestamptz not null,
    primary key (tenant, scope, subject)
);

create index throttles_by_age on kortex_auth.throttles (tenant, updated_at);

create table kortex_auth.messages (
    tenant uuid not null references kortex_auth.tenants (id),
    id uuid not null,
    kind text not null,
    sealed bytea not null,
    attempts integer not null default 0,
    due_at timestamptz not null,
    created_at timestamptz not null,
    primary key (tenant, id)
);

create index messages_by_due on kortex_auth.messages (due_at);

create table kortex_auth.audit (
    tenant uuid not null references kortex_auth.tenants (id),
    id uuid not null,
    at timestamptz not null,
    action text not null,
    outcome text not null,
    actor text,
    account uuid,
    network text,
    details jsonb not null default '{}',
    primary key (tenant, id)
);

create index audit_by_time on kortex_auth.audit (tenant, at);
create index audit_by_account on kortex_auth.audit (tenant, account, at);

do $$
declare
    named text;
begin
    foreach named in array array[
        'accounts', 'identifiers', 'attributes', 'passwords', 'authenticators', 'passkeys', 'recovery_codes',
        'sessions', 'devices', 'attempts', 'tickets', 'throttles', 'audit'
    ] loop
        execute format('alter table kortex_auth.%I enable row level security', named);
        execute format('alter table kortex_auth.%I force row level security', named);
        execute format(
            'create policy tenant on kortex_auth.%I '
            'using (tenant = nullif(current_setting(''kortex_auth.tenant'', true), '''')::uuid) '
            'with check (tenant = nullif(current_setting(''kortex_auth.tenant'', true), '''')::uuid)',
            named
        );
    end loop;
end
$$;
