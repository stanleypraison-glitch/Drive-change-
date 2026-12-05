-- Family Accounts: shared household money tracking for one family.
--
-- Every synced table carries the same bookkeeping columns:
--   id          uuid made on the phone, so rows can be created offline
--   family_id   the family the row belongs to (Row Level Security keys off it)
--   updated_at  set by the server on every write; phones pull rows changed since their last sync
--   deleted     soft delete, so a delete on one phone reaches the other

-- ---------------------------------------------------------------------------
-- Families and members
-- ---------------------------------------------------------------------------

create table public.families (
  id          uuid primary key default gen_random_uuid(),
  name        text not null check (char_length(name) between 1 and 80),
  invite_code text not null unique,
  created_by  uuid references auth.users (id) on delete set null,
  created_at  timestamptz not null default now()
);

create table public.family_members (
  family_id    uuid not null references public.families (id) on delete cascade,
  user_id      uuid not null references auth.users (id) on delete cascade,
  display_name text not null check (char_length(display_name) between 1 and 60),
  joined_at    timestamptz not null default now(),
  primary key (family_id, user_id)
);
create index family_members_user_id_idx on public.family_members (user_id);

-- True when the signed-in user belongs to the given family.
-- SECURITY DEFINER so policies on family_members can use it without recursion.
create or replace function public.is_family_member(fid uuid)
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

-- ---------------------------------------------------------------------------
-- Synced data tables
-- ---------------------------------------------------------------------------

create table public.wallets (
  id                    uuid primary key,
  family_id             uuid not null references public.families (id) on delete cascade,
  name                  text not null check (char_length(name) between 1 and 60),
  type                  text not null check (type in ('CASH', 'BANK', 'UPI', 'CARD', 'OTHER')),
  opening_balance_minor bigint not null default 0,
  archived              boolean not null default false,
  created_by            uuid,
  created_at            timestamptz not null default now(),
  updated_at            timestamptz not null default now(),
  deleted               boolean not null default false
);

create table public.categories (
  id           uuid primary key,
  family_id    uuid not null references public.families (id) on delete cascade,
  name         text not null check (char_length(name) between 1 and 60),
  kind         text not null check (kind in ('EXPENSE', 'INCOME')),
  icon         text not null default '',
  budget_minor bigint not null default 0 check (budget_minor >= 0),
  archived     boolean not null default false,
  created_by   uuid,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now(),
  deleted      boolean not null default false
);

create table public.transactions (
  id           uuid primary key,
  family_id    uuid not null references public.families (id) on delete cascade,
  type         text not null check (type in ('EXPENSE', 'INCOME', 'TRANSFER')),
  amount_minor bigint not null check (amount_minor > 0),
  wallet_id    uuid not null,
  to_wallet_id uuid,
  category_id  uuid,
  occurred_on  date not null,
  note         text not null default '',
  created_by   uuid,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now(),
  deleted      boolean not null default false,
  check (type <> 'TRANSFER' or (to_wallet_id is not null and to_wallet_id <> wallet_id))
);

create table public.loans (
  id         uuid primary key,
  family_id  uuid not null references public.families (id) on delete cascade,
  person     text not null check (char_length(person) between 1 and 80),
  direction  text not null check (direction in ('GIVEN', 'TAKEN')),
  note       text not null default '',
  closed     boolean not null default false,
  created_by uuid,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted    boolean not null default false
);

create table public.loan_entries (
  id           uuid primary key,
  family_id    uuid not null references public.families (id) on delete cascade,
  loan_id      uuid not null,
  kind         text not null check (kind in ('PRINCIPAL', 'REPAYMENT')),
  amount_minor bigint not null check (amount_minor > 0),
  wallet_id    uuid,
  occurred_on  date not null,
  note         text not null default '',
  created_by   uuid,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now(),
  deleted      boolean not null default false
);

-- Server-owned bookkeeping: updated_at on every write, created_by on insert.
create or replace function public.touch_row()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at := clock_timestamp();
  if tg_op = 'INSERT' and new.created_by is null then
    new.created_by := auth.uid();
  end if;
  return new;
end;
$$;

do $$
declare
  t text;
begin
  foreach t in array array['wallets', 'categories', 'transactions', 'loans', 'loan_entries'] loop
    execute format('create index %I on public.%I (family_id, updated_at)', t || '_sync_idx', t);
    execute format(
      'create trigger touch_row before insert or update on public.%I for each row execute function public.touch_row()', t);
    execute format('alter table public.%I enable row level security', t);
    execute format(
      'create policy "Family members can read" on public.%I for select to authenticated using (public.is_family_member(family_id))', t);
    execute format(
      'create policy "Family members can add" on public.%I for insert to authenticated with check (public.is_family_member(family_id))', t);
    execute format(
      'create policy "Family members can change" on public.%I for update to authenticated using (public.is_family_member(family_id)) with check (public.is_family_member(family_id))', t);
    -- No delete policy: phones soft-delete by setting deleted = true.
    execute format('revoke all on public.%I from anon, authenticated', t);
    execute format('grant select, insert, update on public.%I to authenticated', t);
  end loop;
end;
$$;

create index transactions_family_date_idx on public.transactions (family_id, occurred_on);
create index loan_entries_loan_idx on public.loan_entries (loan_id);

-- ---------------------------------------------------------------------------
-- Row Level Security for families and members
-- ---------------------------------------------------------------------------

alter table public.families enable row level security;
alter table public.family_members enable row level security;

create policy "Members can read their family" on public.families
  for select to authenticated using (public.is_family_member(id));
create policy "Members can rename their family" on public.families
  for update to authenticated using (public.is_family_member(id)) with check (public.is_family_member(id));

create policy "Members can see each other" on public.family_members
  for select to authenticated using (public.is_family_member(family_id));
create policy "Members can change their own name" on public.family_members
  for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

revoke all on public.families from anon;
revoke all on public.family_members from anon;
revoke all on public.families from authenticated;
revoke all on public.family_members from authenticated;
grant select on public.families to authenticated;
grant update (name) on public.families to authenticated;
grant select on public.family_members to authenticated;
grant update (display_name) on public.family_members to authenticated;

-- ---------------------------------------------------------------------------
-- Creating and joining a family
-- ---------------------------------------------------------------------------

-- 8 characters from an alphabet without look-alikes (no 0/O, 1/I/L): about 40 bits.
create or replace function public.random_invite_code()
returns text
language plpgsql
volatile
set search_path = ''
as $$
declare
  alphabet constant text := 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';
  code text := '';
  b int;
begin
  while char_length(code) < 8 loop
    b := get_byte(uuid_send(gen_random_uuid()), 0);
    -- 31 letters: reject the top of the byte range so every letter is equally likely.
    if b < 248 then
      code := code || substr(alphabet, 1 + (b % 31), 1);
    end if;
  end loop;
  return code;
end;
$$;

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

create or replace function public.join_family(p_code text, p_display_name text)
returns public.families
language plpgsql
security definer
set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  fam public.families;
begin
  if uid is null then
    raise exception 'Please sign in first.';
  end if;
  if coalesce(trim(p_display_name), '') = '' then
    raise exception 'Your name is required.';
  end if;

  select * into fam from public.families
  where invite_code = upper(replace(trim(p_code), ' ', ''));
  if not found then
    raise exception 'That invite code was not found. Check it and try again.';
  end if;

  if exists (select 1 from public.family_members where user_id = uid and family_id = fam.id) then
    return fam;
  end if;
  if exists (select 1 from public.family_members where user_id = uid) then
    raise exception 'You are already in another family.';
  end if;
  if (select count(*) from public.family_members where family_id = fam.id) >= 10 then
    raise exception 'This family already has 10 members.';
  end if;

  insert into public.family_members (family_id, user_id, display_name)
  values (fam.id, uid, trim(p_display_name));

  return fam;
end;
$$;

revoke all on function public.is_family_member(uuid) from public, anon;
revoke all on function public.random_invite_code() from public, anon, authenticated;
revoke all on function public.create_family(text, text) from public, anon;
revoke all on function public.join_family(text, text) from public, anon;
revoke all on function public.touch_row() from public, anon, authenticated;
grant execute on function public.is_family_member(uuid) to authenticated;
grant execute on function public.create_family(text, text) to authenticated;
grant execute on function public.join_family(text, text) to authenticated;
