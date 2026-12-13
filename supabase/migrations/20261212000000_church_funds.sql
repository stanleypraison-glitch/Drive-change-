-- Church money (and any other fund the family looks after for someone else).
--
-- A transaction with fund_id set belongs to that fund, not to the family:
--   EXPENSE = spent for the fund (from fund money being held, or from our own pocket)
--   INCOME  = received from the fund (an advance, or paying us back)
-- The fund's balance is what it owes the family: spent minus received.
-- Negative means the family is holding the fund's money.

create table public.funds (
  id         uuid primary key,
  family_id  uuid not null references public.families (id) on delete cascade,
  name       text not null check (char_length(name) between 1 and 60),
  archived   boolean not null default false,
  created_by uuid,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted    boolean not null default false
);

create index funds_sync_idx on public.funds (family_id, updated_at);
create trigger touch_row before insert or update on public.funds
  for each row execute function public.touch_row();

alter table public.funds enable row level security;
create policy "Family members can read" on public.funds
  for select to authenticated using (private.is_family_member(family_id));
create policy "Family members can add" on public.funds
  for insert to authenticated with check (private.is_family_member(family_id));
create policy "Family members can change" on public.funds
  for update to authenticated using (private.is_family_member(family_id)) with check (private.is_family_member(family_id));
revoke all on public.funds from anon, authenticated;
grant select, insert, update on public.funds to authenticated;

alter table public.transactions add column fund_id uuid;
create index transactions_fund_idx on public.transactions (fund_id) where fund_id is not null;

-- Every family starts with a "Church" fund.
insert into public.funds (id, family_id, name, created_by)
select gen_random_uuid(), f.id, 'Church', f.created_by from public.families f;

-- New families get one too.
create or replace function public.create_family(p_name text, p_display_name text)
returns public.families
language plpgsql
security definer
set search_path = ''
as $$
declare
  uid  uuid := auth.uid();
  fam  public.families;
  code text;
begin
  if uid is null then
    raise exception 'Please sign in first.';
  end if;
  if exists (select 1 from public.family_members where user_id = uid) then
    raise exception 'You are already in a family.';
  end if;
  if coalesce(trim(p_name), '') = '' or coalesce(trim(p_display_name), '') = '' then
    raise exception 'Family name and your name are required.';
  end if;

  loop
    code := public.random_invite_code();
    exit when not exists (select 1 from public.families where invite_code = code);
  end loop;

  insert into public.families (name, invite_code, created_by)
  values (trim(p_name), code, uid)
  returning * into fam;

  insert into public.family_members (family_id, user_id, display_name)
  values (fam.id, uid, trim(p_display_name));

  insert into public.wallets (id, family_id, name, type, created_by)
  values
    (gen_random_uuid(), fam.id, 'Cash', 'CASH', uid),
    (gen_random_uuid(), fam.id, 'Bank', 'BANK', uid),
    (gen_random_uuid(), fam.id, 'UPI / GPay', 'UPI', uid);

  insert into public.funds (id, family_id, name, created_by)
  values (gen_random_uuid(), fam.id, 'Church', uid);

  insert into public.categories (id, family_id, name, kind, icon, created_by)
  select gen_random_uuid(), fam.id, c.name, c.kind, c.icon, uid
  from (values
    ('Groceries', 'EXPENSE', '🛒'),
    ('Vegetables & Fruits', 'EXPENSE', '🥦'),
    ('Milk', 'EXPENSE', '🥛'),
    ('Rent', 'EXPENSE', '🏠'),
    ('Electricity', 'EXPENSE', '💡'),
    ('Gas & Water', 'EXPENSE', '🔥'),
    ('Mobile & Internet', 'EXPENSE', '📱'),
    ('Fuel & Transport', 'EXPENSE', '⛽'),
    ('Education', 'EXPENSE', '🎓'),
    ('Medical', 'EXPENSE', '🏥'),
    ('Clothing', 'EXPENSE', '👕'),
    ('Eating Out', 'EXPENSE', '🍽️'),
    ('Tithes & Offerings', 'EXPENSE', '🙏'),
    ('Gifts', 'EXPENSE', '🎁'),
    ('Household', 'EXPENSE', '🧹'),
    ('Repairs', 'EXPENSE', '🔧'),
    ('Insurance', 'EXPENSE', '🛡️'),
    ('Other', 'EXPENSE', '📦'),
    ('Salary', 'INCOME', '💼'),
    ('Business', 'INCOME', '🏪'),
    ('Gifts Received', 'INCOME', '🎁'),
    ('Interest', 'INCOME', '📈'),
    ('Other Income', 'INCOME', '💰')
  ) as c (name, kind, icon);

  return fam;
end;
$$;

revoke all on function public.create_family(text, text) from public, anon;
grant execute on function public.create_family(text, text) to authenticated;
