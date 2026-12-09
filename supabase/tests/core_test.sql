begin;
create extension if not exists pgtap with schema extensions;
select plan(25);

insert into auth.users (id, email) values
  ('00000000-0000-0000-0000-00000000000a', 'ala@example.test'),
  ('00000000-0000-0000-0000-00000000000b', 'obcy@example.test');

create function pg_temp.login(uid text) returns void language sql as $$
  select set_config('request.jwt.claims',
                    json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

set local role authenticated;

-- Ala builds: cellar > box > item
select pg_temp.login('00000000-0000-0000-0000-00000000000a');
select set_config('t.home', public.create_household('Dom', 'Ala')::text, true);
select is((select role from public.household_members), 'owner', 'creator becomes owner');

select lives_ok($$ insert into public.places (id, household_id, parent_id, name, kind) values
  ('10000000-0000-0000-0000-000000000001', current_setting('t.home')::uuid, null, 'Piwnica', 'room'),
  ('10000000-0000-0000-0000-000000000002', current_setting('t.home')::uuid,
   '10000000-0000-0000-0000-000000000001', 'Karton', 'box') $$, 'member adds places');
select lives_ok($$ insert into public.items (id, household_id, place_id, name) values
  ('20000000-0000-0000-0000-000000000001', current_setting('t.home')::uuid,
   '10000000-0000-0000-0000-000000000002', 'Lampki') $$, 'member adds an item');
select lives_ok($$ insert into public.items (id, household_id, place_id, name, category, author, barcode)
  values ('20000000-0000-0000-0000-000000000002', current_setting('t.home')::uuid,
   '10000000-0000-0000-0000-000000000002', 'Ostatnie życzenie', 'book', 'Andrzej Sapkowski',
   '9788375780635') $$, 'member adds a book');
select lives_ok($$ insert into public.items (id, household_id, place_id, name, category, tags)
  values ('20000000-0000-0000-0000-000000000003', current_setting('t.home')::uuid,
   '10000000-0000-0000-0000-000000000002', 'Kurtka', 'clothes', array['dla chłopca', 'rozmiar 128']) $$,
  'member adds clothes with tags');
select throws_ok($$ update public.items set tags = array[' ']
  where id = '20000000-0000-0000-0000-000000000003' $$, '23514', null, 'empty tag is refused');
select throws_ok($$ update public.items set category = 'car'
  where id = '20000000-0000-0000-0000-000000000003' $$, '23514', null, 'unknown kind is refused');
select lives_ok($$ insert into storage.objects (bucket_id, name)
  values ('photos', current_setting('t.home') || '/x/1.jpg') $$, 'member adds a photo');

select throws_ok($$ select public.move_place('10000000-0000-0000-0000-000000000001',
  '10000000-0000-0000-0000-000000000002') $$, 'P0001', 'place_cycle', 'no loops in the tree');
select throws_ok($$ update public.places set deleted_at = now()
  where id = '10000000-0000-0000-0000-000000000002' $$, 'P0001', 'place_not_empty',
  'a full box cannot be deleted');
select lives_ok($$ select public.move_items(array['20000000-0000-0000-0000-000000000001']::uuid[],
  '10000000-0000-0000-0000-000000000001') $$, 'item moves');
select is((select count(*)::int from public.activity_log where action = 'moved'), 1,
  'the move is in the history');
select throws_ok($$ update public.places set qr_code = 'X' $$, '42501', null,
  'QR code cannot be changed');
select set_config('t.code', public.create_invite(current_setting('t.home')::uuid), true);

-- A stranger
select pg_temp.login('00000000-0000-0000-0000-00000000000b');
select is_empty('select 1 from public.households', 'stranger sees no household');
select is_empty('select 1 from public.places', 'stranger sees no places');
select is_empty('select 1 from public.items', 'stranger sees no items');
select is_empty('select 1 from public.activity_log', 'stranger sees no history');
select is_empty($$ select 1 from storage.objects where bucket_id = 'photos' $$,
  'stranger sees no photos');
select throws_ok($$ insert into storage.objects (bucket_id, name)
  values ('photos', current_setting('t.home') || '/x/2.jpg') $$, '42501', null,
  'stranger cannot add photos');
select throws_ok($$ insert into public.household_members (household_id, user_id, display_name)
  values (current_setting('t.home')::uuid, auth.uid(), 'X') $$, '42501', null,
  'stranger cannot add themselves');
select throws_ok($$ select public.move_items(
  array['20000000-0000-0000-0000-000000000001']::uuid[],
  '10000000-0000-0000-0000-000000000002') $$, 'P0001', 'item_missing',
  'stranger cannot move items');
select throws_ok($$ select public.create_invite(current_setting('t.home')::uuid) $$,
  '42501', 'not_owner', 'stranger cannot invite');

-- The stranger accepts an invitation
select lives_ok($$ select public.accept_invite(lower(current_setting('t.code')), 'Bolek') $$,
  'invitation works');
select is((select count(*)::int from public.items), 3, 'new member sees items');

reset role;
select isnt((select used_at from public.invites where code = current_setting('t.code')), null,
  'invitation is single use');

select * from finish();
rollback;
