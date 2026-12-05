-- The membership check is only needed by the Row Level Security policies,
-- so keep it in a schema the REST API does not expose.

create schema if not exists private;
grant usage on schema private to authenticated;

create or replace function private.is_family_member(fid uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.family_members m
    where m.family_id = fid and m.user_id = (select auth.uid())
  );
$$;

revoke all on function private.is_family_member(uuid) from public, anon;
grant execute on function private.is_family_member(uuid) to authenticated;

do $$
declare
  t text;
begin
  foreach t in array array['wallets', 'categories', 'transactions', 'loans', 'loan_entries'] loop
    execute format(
      'alter policy "Family members can read" on public.%I using (private.is_family_member(family_id))', t);
    execute format(
      'alter policy "Family members can add" on public.%I with check (private.is_family_member(family_id))', t);
    execute format(
      'alter policy "Family members can change" on public.%I using (private.is_family_member(family_id)) with check (private.is_family_member(family_id))', t);
  end loop;
end;
$$;

alter policy "Members can read their family" on public.families
  using (private.is_family_member(id));
alter policy "Members can rename their family" on public.families
  using (private.is_family_member(id)) with check (private.is_family_member(id));
alter policy "Members can see each other" on public.family_members
  using (private.is_family_member(family_id));

drop function public.is_family_member(uuid);

create index families_created_by_idx on public.families (created_by);
