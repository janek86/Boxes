-- Boxes: households, places, items, photos, with access limited to household members.

create extension if not exists pgcrypto with schema extensions;

-- Helpers live outside the schemas exposed by the API.
create schema private;
grant usage on schema private to authenticated;

create function private.random_code(len int) returns text
language sql volatile set search_path = ''
as $$
  -- 32 characters without the ambiguous 0/O and 1/I, so byte % 32 is unbiased.
  select string_agg(
    substr('ABCDEFGHJKLMNPQRSTUVWXYZ23456789', get_byte(b.bytes, i) % 32 + 1, 1), '')
  from (select extensions.gen_random_bytes(len) as bytes) b,
       generate_series(0, len - 1) i
$$;
grant execute on function private.random_code(int) to authenticated;

-- Tables -------------------------------------------------------------------

create table public.households (
  id uuid primary key default gen_random_uuid(),
  name text not null check (length(trim(name)) between 1 and 100),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table public.household_members (
  household_id uuid not null references public.households on delete cascade,
  user_id uuid not null references auth.users on delete cascade,
  role text not null default 'member' check (role in ('owner', 'member')),
  display_name text not null check (length(trim(display_name)) between 1 and 60),
  joined_at timestamptz not null default now(),
  primary key (household_id, user_id)
);
create index on public.household_members (user_id);

create table public.invites (
  id uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households on delete cascade,
  code text not null unique default private.random_code(8),
  created_by uuid references auth.users on delete set null,
  expires_at timestamptz not null default now() + interval '7 days',
  used_at timestamptz
);
create index on public.invites (household_id);

create table public.places (
  id uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households on delete cascade,
  parent_id uuid,
  name text not null check (length(trim(name)) between 1 and 100),
  kind text not null default 'box' check (kind in ('room', 'furniture', 'box', 'other')),
  photo_path text,
  qr_code text not null unique default private.random_code(12),
  created_by uuid default auth.uid() references auth.users on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  unique (household_id, id),
  foreign key (household_id, parent_id) references public.places (household_id, id),
  check (parent_id <> id)
);
create index on public.places (household_id, parent_id);
create index on public.places (household_id, updated_at);

create table public.items (
  id uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households on delete cascade,
  place_id uuid not null,
  name text not null check (length(trim(name)) between 1 and 200),
  description text not null default '' check (length(description) <= 5000),
  quantity int not null default 1 check (quantity > 0),
  status text not null default 'keep'
    check (status in ('keep', 'for_sale', 'to_give', 'lent', 'sold', 'given', 'discarded')),
  price_minor bigint check (price_minor >= 0),
  currency text not null default 'PLN' check (currency ~ '^[A-Z]{3}$'),
  lent_to text check (length(lent_to) <= 100),
  created_by uuid default auth.uid() references auth.users on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  unique (household_id, id),
  foreign key (household_id, place_id) references public.places (household_id, id)
);
create index on public.items (household_id, place_id);
create index on public.items (household_id, updated_at);

create table public.item_photos (
  id uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households on delete cascade,
  item_id uuid not null,
  storage_path text not null unique,
  position int not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  foreign key (household_id, item_id) references public.items (household_id, id),
  check (storage_path = household_id || '/' || item_id || '/' || id || '.jpg')
);
create index on public.item_photos (household_id, item_id);
create index on public.item_photos (household_id, updated_at);

create table public.tags (
  id uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households on delete cascade,
  name text not null check (length(trim(name)) between 1 and 40),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  unique (household_id, id)
);
create unique index on public.tags (household_id, lower(name)) where deleted_at is null;

create table public.item_tags (
  household_id uuid not null references public.households on delete cascade,
  item_id uuid not null,
  tag_id uuid not null,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (item_id, tag_id),
  foreign key (household_id, item_id) references public.items (household_id, id),
  foreign key (household_id, tag_id) references public.tags (household_id, id)
);
create index on public.item_tags (household_id, updated_at);

create table public.activity_log (
  id bigint generated always as identity primary key,
  household_id uuid not null references public.households on delete cascade,
  actor_id uuid references auth.users on delete set null,
  entity text not null check (entity in ('place', 'item')),
  entity_id uuid not null,
  action text not null check (action in ('created', 'moved', 'updated', 'deleted')),
  details jsonb not null default '{}',
  created_at timestamptz not null default now()
);
create index on public.activity_log (household_id, created_at desc);

-- Triggers -----------------------------------------------------------------

create function private.touch() returns trigger
language plpgsql set search_path = ''
as $$
begin
  new.updated_at := clock_timestamp();
  return new;
end $$;

-- Serializes tree changes in one household: without it two simultaneous moves
-- could form a loop, or an item could land in a box that is being deleted.
create function private.lock_household(hid uuid) returns void
language sql volatile set search_path = ''
as $$ select pg_advisory_xact_lock(hashtextextended(hid::text, 0)) $$;

create function private.check_place() returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  perform private.lock_household(new.household_id);

  if new.deleted_at is null and new.parent_id is not null then
    if not exists (select 1 from public.places
                   where id = new.parent_id and household_id = new.household_id
                     and deleted_at is null) then
      raise exception 'target_place_missing' using errcode = 'P0001';
    end if;
    if exists (
      with recursive up as (
        select p.id, p.parent_id from public.places p where p.id = new.parent_id
        union
        select p.id, p.parent_id from public.places p join up on p.id = up.parent_id
      ) select 1 from up where up.id = new.id
    ) then
      raise exception 'place_cycle' using errcode = 'P0001';
    end if;
  end if;

  if tg_op = 'UPDATE' and new.deleted_at is not null and old.deleted_at is null and (
    exists (select 1 from public.places where parent_id = new.id and deleted_at is null)
    or exists (select 1 from public.items where place_id = new.id and deleted_at is null)
  ) then
    raise exception 'place_not_empty' using errcode = 'P0001';
  end if;
  return new;
end $$;

create function private.check_item() returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  perform private.lock_household(new.household_id);
  if new.deleted_at is null and not exists (
    select 1 from public.places
    where id = new.place_id and household_id = new.household_id and deleted_at is null
  ) then
    raise exception 'target_place_missing' using errcode = 'P0001';
  end if;
  return new;
end $$;

create function private.log_change() returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  kind text := tg_argv[0];
  parent_column text := tg_argv[1];
  before jsonb := case when tg_op = 'UPDATE' then to_jsonb(old) end;
  after jsonb := to_jsonb(new);
  what text;
  info jsonb := jsonb_build_object('name', new.name);
begin
  if tg_op = 'INSERT' then
    what := 'created';
  elsif new.deleted_at is not null and old.deleted_at is null then
    what := 'deleted';
  elsif before -> parent_column is distinct from after -> parent_column then
    what := 'moved';
    info := info || jsonb_build_object(
      'from', before -> parent_column, 'to', after -> parent_column);
  elsif before - 'updated_at' is distinct from after - 'updated_at' then
    what := 'updated';
    if before -> 'status' is distinct from after -> 'status' then
      info := info || jsonb_build_object('status', after -> 'status');
    end if;
  else
    return null;
  end if;
  insert into public.activity_log (household_id, actor_id, entity, entity_id, action, details)
  values (new.household_id, auth.uid(), kind, new.id, what, info);
  return null;
end $$;

create trigger touch before update on public.households
  for each row execute function private.touch();
create trigger touch before insert or update on public.places
  for each row execute function private.touch();
create trigger touch before insert or update on public.items
  for each row execute function private.touch();
create trigger touch before insert or update on public.item_photos
  for each row execute function private.touch();
create trigger touch before insert or update on public.tags
  for each row execute function private.touch();
create trigger touch before insert or update on public.item_tags
  for each row execute function private.touch();

create trigger check_place before insert or update of parent_id, deleted_at on public.places
  for each row execute function private.check_place();
create trigger check_item before insert or update of place_id, deleted_at on public.items
  for each row execute function private.check_item();
create trigger log_change after insert or update on public.places
  for each row execute function private.log_change('place', 'parent_id');
create trigger log_change after insert or update on public.items
  for each row execute function private.log_change('item', 'place_id');

-- Access -------------------------------------------------------------------

create function private.is_member(hid uuid) returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (select 1 from public.household_members
                 where household_id = hid and user_id = (select auth.uid()))
$$;

create function private.is_owner(hid uuid) returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (select 1 from public.household_members
                 where household_id = hid and user_id = (select auth.uid()) and role = 'owner')
$$;

-- Text argument: a malformed storage path must be refused, not raise a cast error.
create function private.can_use_photo_path(path text) returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (select 1 from public.household_members
                 where household_id::text = split_part(path, '/', 1)
                   and user_id = (select auth.uid()))
$$;

revoke execute on all functions in schema private from public;
grant execute on function private.random_code(int), private.is_member(uuid),
  private.is_owner(uuid), private.can_use_photo_path(text) to authenticated;

alter table public.households enable row level security;
alter table public.household_members enable row level security;
alter table public.invites enable row level security;
alter table public.places enable row level security;
alter table public.items enable row level security;
alter table public.item_photos enable row level security;
alter table public.tags enable row level security;
alter table public.item_tags enable row level security;
alter table public.activity_log enable row level security;

-- Start from nothing, then grant only the columns a client may set. Household,
-- author, QR code and timestamps can never be rewritten by a client.
revoke all on all tables in schema public from anon, authenticated;

grant select on public.households, public.household_members, public.places, public.items,
  public.item_photos, public.tags, public.item_tags, public.activity_log to authenticated;
grant update (name) on public.households to authenticated;
grant insert (id, household_id, parent_id, name, kind, photo_path),
  update (parent_id, name, kind, photo_path, deleted_at) on public.places to authenticated;
grant insert (id, household_id, place_id, name, description, quantity, status, price_minor,
              currency, lent_to),
  update (place_id, name, description, quantity, status, price_minor, currency, lent_to,
          deleted_at) on public.items to authenticated;
grant insert (id, household_id, item_id, storage_path, position),
  update (position, deleted_at) on public.item_photos to authenticated;
grant insert (id, household_id, name), update (name, deleted_at) on public.tags to authenticated;
grant insert (household_id, item_id, tag_id), update (deleted_at)
  on public.item_tags to authenticated;

create policy read on public.households for select to authenticated
  using (private.is_member(id));
create policy rename on public.households for update to authenticated
  using (private.is_owner(id)) with check (private.is_owner(id));
create policy read on public.household_members for select to authenticated
  using (private.is_member(household_id));
create policy read on public.activity_log for select to authenticated
  using (private.is_member(household_id));
-- invites: no policy and no grant, reachable only through the functions below.

do $$
declare t text;
begin
  foreach t in array array['places', 'items', 'item_photos', 'tags', 'item_tags'] loop
    execute format('create policy read on public.%I for select to authenticated
                    using (private.is_member(household_id))', t);
    execute format('create policy add on public.%I for insert to authenticated
                    with check (private.is_member(household_id))', t);
    execute format('create policy edit on public.%I for update to authenticated
                    using (private.is_member(household_id))
                    with check (private.is_member(household_id))', t);
  end loop;
end $$;

-- API functions ------------------------------------------------------------

create function public.create_household(household_name text, member_name text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare hid uuid;
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  insert into public.households (name) values (trim(household_name)) returning id into hid;
  insert into public.household_members (household_id, user_id, role, display_name)
  values (hid, auth.uid(), 'owner', trim(member_name));
  return hid;
end $$;

create function public.create_invite(target_household uuid) returns text
language plpgsql security definer set search_path = ''
as $$
declare new_code text;
begin
  if not private.is_owner(target_household) then
    raise exception 'not_owner' using errcode = '42501';
  end if;
  insert into public.invites (household_id, created_by)
  values (target_household, auth.uid()) returning code into new_code;
  return new_code;
end $$;

create function public.accept_invite(invite_code text, member_name text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare inv public.invites;
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  select * into inv from public.invites
  where code = upper(trim(invite_code)) and used_at is null and expires_at > now()
  for update;
  if not found then raise exception 'invite_invalid'; end if;
  -- An existing member must not use up an invitation meant for someone else.
  if private.is_member(inv.household_id) then return inv.household_id; end if;
  insert into public.household_members (household_id, user_id, display_name)
  values (inv.household_id, auth.uid(), trim(member_name));
  update public.invites set used_at = now() where id = inv.id;
  return inv.household_id;
end $$;

-- Security invoker: row level security decides what the caller may move.
create function public.move_items(item_ids uuid[], target_place uuid) returns void
language plpgsql security invoker set search_path = ''
as $$
declare moved int;
begin
  update public.items set place_id = target_place
  where id = any (item_ids) and deleted_at is null;
  get diagnostics moved = row_count;
  if moved <> (select count(distinct x) from unnest(item_ids) x) then
    raise exception 'item_missing';  -- all or nothing
  end if;
end $$;

create function public.move_place(moved_place uuid, target_parent uuid) returns void
language plpgsql security invoker set search_path = ''
as $$
begin
  update public.places set parent_id = target_parent
  where id = moved_place and deleted_at is null;
  if not found then raise exception 'place_missing'; end if;
end $$;

revoke execute on function public.create_household(text, text), public.create_invite(uuid),
  public.accept_invite(text, text), public.move_items(uuid[], uuid),
  public.move_place(uuid, uuid) from public, anon;
grant execute on function public.create_household(text, text), public.create_invite(uuid),
  public.accept_invite(text, text), public.move_items(uuid[], uuid),
  public.move_place(uuid, uuid) to authenticated;

-- Photos: private bucket, first folder of the path is the household id -------

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('photos', 'photos', false, 5242880, array['image/jpeg']);

create policy "household photos read" on storage.objects for select to authenticated
  using (bucket_id = 'photos' and private.can_use_photo_path(name));
create policy "household photos add" on storage.objects for insert to authenticated
  with check (bucket_id = 'photos' and private.can_use_photo_path(name));
create policy "household photos remove" on storage.objects for delete to authenticated
  using (bucket_id = 'photos' and private.can_use_photo_path(name));
