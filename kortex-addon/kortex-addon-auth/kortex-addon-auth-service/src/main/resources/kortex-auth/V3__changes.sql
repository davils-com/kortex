create table kortex_auth.changes (
    id bigint generated always as identity primary key,
    position xid8 not null default pg_current_xact_id(),
    tenant uuid not null,
    kind text not null check (length(kind) between 1 and 32),
    subject text not null check (length(subject) between 1 and 200),
    at timestamptz not null
);

create index changes_by_position on kortex_auth.changes (position, id);
create index changes_by_age on kortex_auth.changes (at);

create function kortex_auth.note_end() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at)
    values (new.tenant, tg_argv[0], new.id::text, new.ended_at);
    return null;
end
$$;

create function kortex_auth.note_closing() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at)
    values (new.tenant, tg_argv[0], new.id::text, new.updated_at);
    return null;
end
$$;

create function kortex_auth.note_removal() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at)
    values (old.tenant, tg_argv[0], old.id::text, greatest(old.updated_at, now()));
    return null;
end
$$;

create function kortex_auth.note_suspension() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at) values (new.id, 'tenant', new.slug, now() + interval '10 seconds');
    return null;
end
$$;

create function kortex_auth.note_keys() returns trigger language plpgsql set search_path = pg_catalog as $$
begin
    insert into kortex_auth.changes (tenant, kind, subject, at) values (new.tenant, 'keys', new.name, now());
    return null;
end
$$;

create trigger sessions_ended after update of ended_at on kortex_auth.sessions
    for each row when (old.ended_at is null and new.ended_at is not null)
    execute function kortex_auth.note_end('session');

create trigger grants_ended after update of ended_at on kortex_auth.grants
    for each row when (old.ended_at is null and new.ended_at is not null)
    execute function kortex_auth.note_end('grant');

create trigger accounts_closed after update of state on kortex_auth.accounts
    for each row when (old.state = 'active' and new.state <> 'active')
    execute function kortex_auth.note_closing('account');

create trigger accounts_removed after delete on kortex_auth.accounts
    for each row when (old.state = 'active')
    execute function kortex_auth.note_removal('account');

create trigger clients_closed after update of state on kortex_auth.clients
    for each row when (old.state = 'active' and new.state <> 'active')
    execute function kortex_auth.note_closing('client');

create trigger clients_removed after delete on kortex_auth.clients
    for each row when (old.state = 'active')
    execute function kortex_auth.note_removal('client');

create trigger tenants_suspended after update of state on kortex_auth.tenants
    for each row when (old.state = 'active' and new.state <> 'active')
    execute function kortex_auth.note_suspension();

create trigger keysets_changed after insert or update on kortex_auth.keysets
    for each row execute function kortex_auth.note_keys();
