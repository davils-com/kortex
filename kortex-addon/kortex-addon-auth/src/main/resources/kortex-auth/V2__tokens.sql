create table kortex_auth.keysets (
    tenant uuid not null references kortex_auth.tenants (id),
    name text not null check (length(name) between 1 and 100),
    revision bigint not null check (revision > 0),
    sealed bytea not null,
    primary key (tenant, name)
);

create table kortex_auth.clients (
    tenant uuid not null references kortex_auth.tenants (id),
    id text not null check (length(id) between 1 and 100),
    name text not null check (length(name) between 1 and 200),
    state text not null check (state in ('active', 'disabled')),
    settings jsonb not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    primary key (tenant, id)
);

create table kortex_auth.client_secrets (
    tenant uuid not null,
    client text not null,
    digest bytea not null,
    created_at timestamptz not null,
    expires_at timestamptz,
    primary key (tenant, client, digest),
    foreign key (tenant, client) references kortex_auth.clients (tenant, id) on delete cascade
);

create table kortex_auth.client_assertions (
    tenant uuid not null,
    client text not null,
    digest bytea not null,
    expires_at timestamptz not null,
    primary key (tenant, client, digest),
    foreign key (tenant, client) references kortex_auth.clients (tenant, id) on delete cascade
);

create index client_assertions_by_expiry on kortex_auth.client_assertions (tenant, expires_at);

create table kortex_auth.authorizations (
    tenant uuid not null,
    digest bytea not null,
    client text not null,
    is_pushed boolean not null,
    request jsonb not null,
    created_at timestamptz not null,
    expires_at timestamptz not null,
    primary key (tenant, digest),
    foreign key (tenant, client) references kortex_auth.clients (tenant, id) on delete cascade
);

create index authorizations_by_expiry on kortex_auth.authorizations (tenant, expires_at);

create table kortex_auth.consents (
    tenant uuid not null,
    account uuid not null,
    client text not null,
    scopes text[] not null,
    granted_at timestamptz not null,
    primary key (tenant, account, client),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade,
    foreign key (tenant, client) references kortex_auth.clients (tenant, id) on delete cascade
);

create table kortex_auth.grants (
    tenant uuid not null,
    id uuid not null,
    client text not null,
    account uuid not null,
    session uuid not null,
    is_offline boolean not null,
    scopes text[] not null,
    audiences text[] not null,
    assurance text not null,
    methods text[] not null,
    authenticated_at timestamptz not null,
    refresh_digest bytea,
    created_at timestamptz not null,
    idles_at timestamptz not null,
    expires_at timestamptz not null,
    ended_at timestamptz,
    primary key (tenant, id),
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade,
    foreign key (tenant, client) references kortex_auth.clients (tenant, id) on delete cascade
);

create index grants_by_account on kortex_auth.grants (tenant, account);
create index grants_by_session on kortex_auth.grants (tenant, session);
create index grants_by_expiry on kortex_auth.grants (tenant, expires_at);

create table kortex_auth.codes (
    tenant uuid not null,
    digest bytea not null,
    grant_id uuid not null,
    redirect text not null,
    challenge text not null,
    nonce text,
    expires_at timestamptz not null,
    used_at timestamptz,
    primary key (tenant, digest),
    foreign key (tenant, grant_id) references kortex_auth.grants (tenant, id) on delete cascade
);

create index codes_by_grant on kortex_auth.codes (tenant, grant_id);
create index codes_by_expiry on kortex_auth.codes (tenant, expires_at);

do $$
declare
    named text;
begin
    foreach named in array array[
        'keysets', 'clients', 'client_secrets', 'client_assertions', 'authorizations', 'consents', 'grants', 'codes'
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
