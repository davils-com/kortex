create table kortex_auth.permissions (
    name text primary key check (length(name) between 1 and 200),
    owner text not null,
    title text not null,
    description text,
    resource text,
    is_critical boolean not null,
    attributes jsonb not null default '{}',
    updated_at timestamptz not null
);

create table kortex_auth.policies (
    tenant uuid not null references kortex_auth.tenants (id),
    version bigint not null check (version > 0),
    document jsonb not null,
    author text not null,
    reason text not null,
    created_at timestamptz not null,
    primary key (tenant, version)
);

create table kortex_auth.units (
    tenant uuid not null references kortex_auth.tenants (id),
    id text not null check (length(id) between 1 and 100),
    parent text,
    name text not null check (length(name) between 1 and 200),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    primary key (tenant, id),
    foreign key (tenant, parent) references kortex_auth.units (tenant, id),
    check (parent is null or parent <> id)
);

create index units_by_parent on kortex_auth.units (tenant, parent);

create table kortex_auth.groups (
    tenant uuid not null references kortex_auth.tenants (id),
    id uuid not null,
    name text not null check (length(name) between 1 and 200),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    primary key (tenant, id),
    unique (tenant, name)
);

create table kortex_auth.members (
    tenant uuid not null,
    group_id uuid not null,
    account uuid not null,
    created_at timestamptz not null,
    primary key (tenant, group_id, account),
    foreign key (tenant, group_id) references kortex_auth.groups (tenant, id) on delete cascade,
    foreign key (tenant, account) references kortex_auth.accounts (tenant, id) on delete cascade
);

create index members_by_account on kortex_auth.members (tenant, account);

create table kortex_auth.assignments (
    tenant uuid not null references kortex_auth.tenants (id),
    id uuid not null,
    subject_kind text not null check (subject_kind in ('user', 'group', 'client', 'service')),
    subject text not null check (length(subject) between 1 and 200),
    kind text not null check (kind in ('standing', 'eligible', 'emergency')),
    state text not null check (state in ('pending', 'active', 'refused', 'ended')),
    role text not null,
    unit text,
    resource_type text,
    resource text,
    begins_at timestamptz,
    ends_at timestamptz,
    reason text not null check (length(reason) between 1 and 1000),
    author text not null,
    decider text,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    primary key (tenant, id),
    foreign key (tenant, unit) references kortex_auth.units (tenant, id),
    check (resource is null or resource_type is not null),
    check (ends_at is null or begins_at is null or ends_at > begins_at)
);

create index assignments_by_subject on kortex_auth.assignments (tenant, subject_kind, subject, state);
create index assignments_by_role on kortex_auth.assignments (tenant, role, state);

create function kortex_auth.note_policy() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at)
    values (coalesce(new.tenant, old.tenant), 'policy', tg_table_name, now());
    return null;
end
$$;

create function kortex_auth.note_membership() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at)
    values (coalesce(new.tenant, old.tenant), 'rights', 'user:' || coalesce(new.account, old.account), now());
    return null;
end
$$;

create function kortex_auth.note_assignment() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at)
    values (new.tenant, 'rights', new.subject_kind || ':' || new.subject, now());
    return null;
end
$$;

create function kortex_auth.end_assignments() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    update kortex_auth.assignments set state = 'ended', updated_at = greatest(updated_at, now())
    where tenant = old.tenant and subject_kind = tg_argv[0] and subject = old.id::text
    and state in ('pending', 'active');
    return null;
end
$$;

create trigger policies_changed after insert on kortex_auth.policies
    for each row execute function kortex_auth.note_policy();
create trigger units_changed after insert or update or delete on kortex_auth.units
    for each row execute function kortex_auth.note_policy();
create trigger members_changed after insert or delete on kortex_auth.members
    for each row execute function kortex_auth.note_membership();
create trigger assignments_changed after insert or update on kortex_auth.assignments
    for each row execute function kortex_auth.note_assignment();
create trigger accounts_unassigned after delete on kortex_auth.accounts
    for each row execute function kortex_auth.end_assignments('user');
create trigger groups_unassigned after delete on kortex_auth.groups
    for each row execute function kortex_auth.end_assignments('group');
create trigger clients_unassigned after delete on kortex_auth.clients
    for each row execute function kortex_auth.end_assignments('client');

create function kortex_auth.trim_audit(tenant uuid, before timestamptz) returns bigint
language plpgsql security definer set search_path = pg_catalog as $$
declare
    trimmed bigint;
begin
    delete from kortex_auth.audit a where a.ctid = any (array(
        select b.ctid from kortex_auth.audit b
        where b.tenant = trim_audit.tenant and b.at < least(before, now() - interval '90 days')
        limit 1000
    ));
    get diagnostics trimmed = row_count;
    return trimmed;
end
$$;

do $$
declare
    named text;
begin
    foreach named in array array['policies', 'units', 'groups', 'members', 'assignments'] loop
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
