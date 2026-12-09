-- Kinds of items with their own fields: books (author, barcode) and clothes (tags such as
-- size or condition). Tags live on the item as a list: one row to sync and to search offline.

create function private.valid_tags(tags text[]) returns boolean
language sql immutable set search_path = ''
as $$
  select cardinality(tags) <= 30
    and not exists (select 1 from unnest(tags) t where t is null or length(trim(t)) not between 1 and 40)
$$;
grant execute on function private.valid_tags(text[]) to authenticated;

alter table public.items
  add column category text not null default 'other' check (category in ('other', 'book', 'clothes')),
  add column author text check (length(author) <= 200),
  add column barcode text check (barcode ~ '^[0-9A-Za-z-]{1,64}$'),
  add column tags text[] not null default '{}' check (private.valid_tags(tags));

grant insert (category, author, barcode, tags), update (category, author, barcode, tags)
  on public.items to authenticated;

-- Never used by the app; replaced by items.tags.
drop table public.item_tags;
drop table public.tags;
