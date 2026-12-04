-- Haushalts-App: Datenbankschema (Supabase, Postgres 17)
-- Mehrere Haushalte; Bewohner mit App-Konto (auth.users) oder nur über den Telegram-Bot.
-- Einspielen: als eine Migration (Supabase-Connector apply_migration oder SQL-Editor).

create schema if not exists private;

-- =====================================================================
-- Tabellen
-- =====================================================================

create table public.households (
  id             uuid primary key default gen_random_uuid(),
  name           text not null check (char_length(name) between 1 and 60),
  invite_code    text not null unique
                 default upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 6)),
  currency       text not null default 'EUR',
  monthly_budget numeric(10,2) check (monthly_budget is null or monthly_budget >= 0),
  created_at     timestamptz not null default now()
);

-- Bewohner eines Haushalts. user_id null = nur per Bot (kein App-Konto).
-- Ein Mensch in zwei Haushalten (Moe) hat zwei Zeilen mit derselben user_id.
create table public.members (
  id               uuid primary key default gen_random_uuid(),
  household_id     uuid not null references public.households(id) on delete cascade,
  user_id          uuid references auth.users(id) on delete set null,
  display_name     text not null check (char_length(display_name) between 1 and 40),
  language         text not null default 'de' check (language in ('de', 'ar', 'en')),
  role             text not null default 'member' check (role in ('owner', 'member')),
  telegram_user_id bigint,
  created_at       timestamptz not null default now(),
  unique (household_id, user_id),
  unique (household_id, telegram_user_id)
);
create index members_user_idx on public.members (user_id);
create index members_telegram_idx on public.members (telegram_user_id);

-- Artikelstamm je Haushalt. kind: recurring = fix/wiederkehrend, one_off = einmalig.
create table public.items (
  id             uuid primary key default gen_random_uuid(),
  household_id   uuid not null references public.households(id) on delete cascade,
  name           text not null check (char_length(name) between 1 and 80),
  category       text not null default 'sonstiges',
  kind           text not null default 'one_off' check (kind in ('recurring', 'one_off')),
  interval_days  int check (interval_days is null or interval_days between 1 and 365),
  default_qty    numeric(10,2) not null default 1 check (default_qty > 0),
  unit           text,
  barcode        text,
  last_price     numeric(10,2),
  last_bought_at timestamptz,
  created_at     timestamptz not null default now(),
  unique (household_id, barcode)
);
create unique index items_household_name_uq on public.items (household_id, lower(name));

create table public.purchases (
  id           uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households(id) on delete cascade,
  paid_by      uuid references public.members(id) on delete set null,
  store        text,
  total        numeric(10,2) not null check (total >= 0),
  category     text not null default 'lebensmittel',
  purchased_at timestamptz not null default now(),
  note         text,
  source       text not null default 'app' check (source in ('app', 'bot')),
  created_at   timestamptz not null default now()
);
create index purchases_household_date_idx on public.purchases (household_id, purchased_at desc);

create table public.purchase_items (
  id           uuid primary key default gen_random_uuid(),
  purchase_id  uuid not null references public.purchases(id) on delete cascade,
  household_id uuid not null references public.households(id) on delete cascade,
  item_id      uuid references public.items(id) on delete set null,
  name         text not null,
  qty          numeric(10,2) not null default 1,
  price        numeric(10,2)
);
create index purchase_items_purchase_idx on public.purchase_items (purchase_id);

-- Einkaufsliste. source: app, bot (Chat/Sprache), auto (fixer Artikel fällig), scan (Barcode)
create table public.list_entries (
  id           uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households(id) on delete cascade,
  item_id      uuid references public.items(id) on delete set null,
  name         text not null check (char_length(name) between 1 and 80),
  qty          numeric(10,2) not null default 1 check (qty > 0),
  unit         text,
  note         text,
  status       text not null default 'open' check (status in ('open', 'done')),
  source       text not null default 'app' check (source in ('app', 'bot', 'auto', 'scan')),
  added_by     uuid references public.members(id) on delete set null,
  created_at   timestamptz not null default now(),
  done_at      timestamptz,
  done_by      uuid references public.members(id) on delete set null,
  purchase_id  uuid references public.purchases(id) on delete set null
);
create index list_entries_household_status_idx on public.list_entries (household_id, status);

-- Einmal-Codes, mit denen ein Bewohner sein Telegram-Konto verknüpft (/start 123456)
create table public.link_codes (
  code       text primary key,
  member_id  uuid not null references public.members(id) on delete cascade,
  expires_at timestamptz not null default now() + interval '1 day'
);

-- Welcher Haushalt beim Bot gerade aktiv ist (für Bewohner in mehreren Haushalten)
create table public.telegram_state (
  telegram_user_id    bigint primary key,
  active_household_id uuid references public.households(id) on delete set null,
  updated_at          timestamptz not null default now()
);

-- Ausgaben je Monat, Kategorie und Zahler (RLS greift über security_invoker)
create view public.monthly_spending with (security_invoker = true) as
select household_id,
       date_trunc('month', purchased_at)::date as month,
       category,
       paid_by,
       sum(total) as total,
       count(*)   as purchases
from public.purchases
group by 1, 2, 3, 4;

-- =====================================================================
-- Hilfsfunktionen für RLS (Schema private wird nicht über die API veröffentlicht)
-- =====================================================================

create or replace function private.is_member(hid uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.members m
                 where m.household_id = hid and m.user_id = auth.uid());
$$;

create or replace function private.is_owner(hid uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.members m
                 where m.household_id = hid and m.user_id = auth.uid() and m.role = 'owner');
$$;

grant usage on schema private to authenticated, service_role;
revoke all on function private.is_member(uuid), private.is_owner(uuid) from public, anon;
grant execute on function private.is_member(uuid), private.is_owner(uuid) to authenticated, service_role;

-- =====================================================================
-- Row Level Security
-- =====================================================================

alter table public.households     enable row level security;
alter table public.members        enable row level security;
alter table public.items          enable row level security;
alter table public.purchases      enable row level security;
alter table public.purchase_items enable row level security;
alter table public.list_entries   enable row level security;
alter table public.link_codes     enable row level security;  -- keine Policy: nur über Funktionen
alter table public.telegram_state enable row level security;  -- keine Policy: nur über Funktionen

create policy households_select on public.households for select to authenticated
  using (private.is_member(id));
create policy households_update on public.households for update to authenticated
  using (private.is_owner(id)) with check (private.is_owner(id));
create policy households_delete on public.households for delete to authenticated
  using (private.is_owner(id));

create policy members_select on public.members for select to authenticated
  using (private.is_member(household_id));
create policy members_update on public.members for update to authenticated
  using (user_id = auth.uid() or private.is_owner(household_id))
  with check (user_id = auth.uid() or private.is_owner(household_id));
create policy members_delete on public.members for delete to authenticated
  using (user_id = auth.uid() or private.is_owner(household_id));

create policy items_all on public.items for all to authenticated
  using (private.is_member(household_id)) with check (private.is_member(household_id));
create policy purchases_all on public.purchases for all to authenticated
  using (private.is_member(household_id)) with check (private.is_member(household_id));
create policy purchase_items_all on public.purchase_items for all to authenticated
  using (private.is_member(household_id)) with check (private.is_member(household_id));
create policy list_entries_all on public.list_entries for all to authenticated
  using (private.is_member(household_id)) with check (private.is_member(household_id));

-- =====================================================================
-- Trigger
-- =====================================================================

-- Listeneintrag ohne item_id: passenden Artikel des Haushalts über den Namen zuordnen
create or replace function private.list_entry_link_item() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_id   uuid;
  v_unit text;
begin
  new.name := trim(new.name);
  if new.item_id is null then
    select i.id, i.unit into v_id, v_unit
    from public.items i
    where i.household_id = new.household_id and lower(i.name) = lower(new.name);
    if v_id is not null then
      new.item_id := v_id;
      new.unit := coalesce(new.unit, v_unit);
    end if;
  end if;
  return new;
end $$;

create trigger list_entries_link_item before insert on public.list_entries
  for each row execute function private.list_entry_link_item();

-- Abhaken: Zeitpunkt setzen und beim Artikel "zuletzt gekauft" aktualisieren
create or replace function private.list_entry_done() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if new.status = 'done' and old.status is distinct from 'done' then
    new.done_at := coalesce(new.done_at, now());
    if new.item_id is not null then
      update public.items set last_bought_at = new.done_at where id = new.item_id;
    end if;
  elsif new.status = 'open' then
    new.done_at := null;
    new.done_by := null;
  end if;
  return new;
end $$;

create trigger list_entries_done before update of status on public.list_entries
  for each row execute function private.list_entry_done();

-- Einkaufsposition mit Preis: letzten Preis am Artikel merken
create or replace function private.purchase_item_price() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if new.item_id is not null and new.price is not null and new.qty > 0 then
    update public.items set last_price = round(new.price / new.qty, 2) where id = new.item_id;
  end if;
  return new;
end $$;

create trigger purchase_items_price after insert on public.purchase_items
  for each row execute function private.purchase_item_price();

-- =====================================================================
-- RPC-Funktionen für die Apps (angemeldete Nutzer)
-- =====================================================================

create or replace function public.create_household(p_name text, p_display_name text, p_language text default 'de')
returns public.households
language plpgsql security definer set search_path = '' as $$
declare h public.households;
begin
  if auth.uid() is null then raise exception 'not authenticated'; end if;
  insert into public.households (name) values (trim(p_name)) returning * into h;
  insert into public.members (household_id, user_id, display_name, language, role)
  values (h.id, auth.uid(), trim(p_display_name), coalesce(p_language, 'de'), 'owner');
  return h;
end $$;

create or replace function public.join_household(p_code text, p_display_name text, p_language text default 'de')
returns public.households
language plpgsql security definer set search_path = '' as $$
declare h public.households;
begin
  if auth.uid() is null then raise exception 'not authenticated'; end if;
  select * into h from public.households where invite_code = upper(trim(p_code));
  if not found then raise exception 'invalid invite code'; end if;
  insert into public.members (household_id, user_id, display_name, language)
  values (h.id, auth.uid(), trim(p_display_name), coalesce(p_language, 'de'))
  on conflict (household_id, user_id) do nothing;
  return h;
end $$;

-- Bewohner ohne App-Konto anlegen (nur Besitzer des Haushalts)
create or replace function public.add_bot_member(p_household uuid, p_display_name text, p_language text default 'de')
returns public.members
language plpgsql security definer set search_path = '' as $$
declare m public.members;
begin
  if not private.is_owner(p_household) then raise exception 'not allowed'; end if;
  insert into public.members (household_id, display_name, language)
  values (p_household, trim(p_display_name), coalesce(p_language, 'de'))
  returning * into m;
  return m;
end $$;

-- 6-stelligen Code erzeugen, mit dem ein Bewohner den Telegram-Bot verknüpft
create or replace function public.create_link_code(p_member uuid)
returns text
language plpgsql security definer set search_path = '' as $$
declare
  m public.members;
  c text;
begin
  select * into m from public.members where id = p_member;
  -- coalesce: Bewohner ohne App haben user_id null; ohne coalesce wäre die Bedingung null und würde nie greifen
  if not found or not (coalesce(m.user_id = auth.uid(), false) or private.is_owner(m.household_id)) then
    raise exception 'not allowed';
  end if;
  delete from public.link_codes where member_id = p_member or expires_at < now();
  loop
    c := lpad(floor(random() * 1000000)::int::text, 6, '0');
    begin
      insert into public.link_codes (code, member_id) values (c, p_member);
      return c;
    exception when unique_violation then
      null;  -- Code schon vergeben, neuen versuchen
    end;
  end loop;
end $$;

-- Fixe Artikel, deren Intervall abgelaufen ist, auf die Liste setzen. Gibt die Anzahl zurück.
-- Angemeldete Nutzer: nur eigene Haushalte. service_role (Zeitplan in n8n): alle.
create or replace function public.refresh_auto_list(p_household uuid default null)
returns int
language plpgsql security definer set search_path = '' as $$
declare n int;
begin
  insert into public.list_entries (household_id, item_id, name, qty, unit, source)
  select i.household_id, i.id, i.name, i.default_qty, i.unit, 'auto'
  from public.items i
  where i.kind = 'recurring'
    and i.interval_days is not null
    and coalesce(i.last_bought_at, i.created_at) + make_interval(days => i.interval_days) <= now()
    and (p_household is null or i.household_id = p_household)
    and (auth.uid() is null or private.is_member(i.household_id))
    and not exists (select 1 from public.list_entries e
                    where e.item_id = i.id and e.status = 'open');
  get diagnostics n = row_count;
  return n;
end $$;

-- =====================================================================
-- RPC-Funktionen für den Bot (nur service_role, aufgerufen von n8n)
-- =====================================================================

create or replace function public.bot_link(p_code text, p_telegram_user_id bigint)
returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  lc public.link_codes;
  m  public.members;
  h  public.households;
begin
  select * into lc from public.link_codes where code = trim(p_code) and expires_at > now();
  if not found then return jsonb_build_object('ok', false); end if;
  select * into m from public.members where id = lc.member_id;
  -- dieselbe Telegram-ID darf je Haushalt nur einem Bewohner gehören
  update public.members set telegram_user_id = null
   where household_id = m.household_id and telegram_user_id = p_telegram_user_id and id <> m.id;
  update public.members set telegram_user_id = p_telegram_user_id where id = m.id;
  delete from public.link_codes where code = lc.code;
  insert into public.telegram_state (telegram_user_id, active_household_id)
  values (p_telegram_user_id, m.household_id)
  on conflict (telegram_user_id) do update
    set active_household_id = excluded.active_household_id, updated_at = now();
  select * into h from public.households where id = m.household_id;
  return jsonb_build_object('ok', true, 'household', h.name,
                            'display_name', m.display_name, 'language', m.language);
end $$;

-- Alles, was das Sprachmodell für eine Nachricht wissen muss
create or replace function public.bot_context(p_telegram_user_id bigint)
returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  hid uuid;
  m   public.members;
begin
  select s.active_household_id into hid
  from public.telegram_state s
  join public.members x on x.household_id = s.active_household_id
                       and x.telegram_user_id = p_telegram_user_id
  where s.telegram_user_id = p_telegram_user_id;

  if hid is null then
    select x.household_id into hid from public.members x
    where x.telegram_user_id = p_telegram_user_id
    order by x.created_at limit 1;
  end if;

  if hid is null then
    return jsonb_build_object('linked', false);
  end if;

  select * into m from public.members
  where household_id = hid and telegram_user_id = p_telegram_user_id;

  return jsonb_build_object(
    'linked', true,
    'member_id', m.id,
    'display_name', m.display_name,
    'language', m.language,
    'active_household', (select jsonb_build_object('id', h.id, 'name', h.name,
                                                   'currency', h.currency, 'monthly_budget', h.monthly_budget)
                         from public.households h where h.id = hid),
    'households', (select coalesce(jsonb_agg(jsonb_build_object('id', h.id, 'name', h.name) order by h.name), '[]')
                   from public.members x join public.households h on h.id = x.household_id
                   where x.telegram_user_id = p_telegram_user_id),
    'open_list', (select coalesce(jsonb_agg(jsonb_build_object('name', e.name, 'qty', e.qty, 'unit', e.unit)
                                            order by e.created_at), '[]')
                  from (select * from public.list_entries
                        where household_id = hid and status = 'open'
                        order by created_at limit 100) e),
    'known_items', (select coalesce(jsonb_agg(jsonb_build_object('name', i.name, 'kind', i.kind,
                                                                 'category', i.category, 'unit', i.unit)
                                              order by i.name), '[]')
                    from (select * from public.items where household_id = hid
                          order by name limit 300) i),
    'month_spent', (select coalesce(sum(p.total), 0) from public.purchases p
                    where p.household_id = hid
                      and p.purchased_at >= date_trunc('month', now()))
  );
end $$;

-- Aktionen ausführen, die das Sprachmodell aus der Nachricht erkannt hat.
-- p_actions: [{"type": "add"|"bought"|"remove"|"purchase"|"switch_household",
--              "name", "qty", "unit", "total", "store", "category", "household"}]
create or replace function public.bot_apply(p_telegram_user_id bigint, p_actions jsonb)
returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  ctx  jsonb := public.bot_context(p_telegram_user_id);
  hid  uuid;
  mid  uuid;
  a    jsonb;
  n    int;
  added int := 0; bought int := 0; removed int := 0; purchased int := 0;
  switched text;
begin
  if not coalesce((ctx->>'linked')::boolean, false) then
    return jsonb_build_object('ok', false, 'error', 'not linked');
  end if;
  hid := (ctx->'active_household'->>'id')::uuid;
  mid := (ctx->>'member_id')::uuid;

  for a in select * from jsonb_array_elements(coalesce(p_actions, '[]'::jsonb)) loop
    case a->>'type'
      when 'switch_household' then
        select h.id, h.name into hid, switched
        from public.households h
        join public.members x on x.household_id = h.id and x.telegram_user_id = p_telegram_user_id
        where lower(h.name) = lower(trim(a->>'household'))
        limit 1;
        if switched is null then
          hid := (ctx->'active_household'->>'id')::uuid;
        else
          select x.id into mid from public.members x
          where x.household_id = hid and x.telegram_user_id = p_telegram_user_id;
          insert into public.telegram_state (telegram_user_id, active_household_id)
          values (p_telegram_user_id, hid)
          on conflict (telegram_user_id) do update
            set active_household_id = excluded.active_household_id, updated_at = now();
        end if;
      when 'add' then
        insert into public.list_entries (household_id, name, qty, unit, source, added_by)
        values (hid, a->>'name', coalesce((a->>'qty')::numeric, 1), nullif(a->>'unit', ''), 'bot', mid);
        added := added + 1;
      when 'bought' then
        update public.list_entries set status = 'done', done_by = mid
        where household_id = hid and status = 'open' and lower(name) = lower(trim(a->>'name'));
        get diagnostics n = row_count;
        bought := bought + n;
      when 'remove' then
        delete from public.list_entries
        where household_id = hid and status = 'open' and lower(name) = lower(trim(a->>'name'));
        get diagnostics n = row_count;
        removed := removed + n;
      when 'purchase' then
        insert into public.purchases (household_id, paid_by, store, total, category, source)
        values (hid, mid, nullif(a->>'store', ''), (a->>'total')::numeric,
                coalesce(nullif(a->>'category', ''), 'lebensmittel'), 'bot');
        purchased := purchased + 1;
      else
        null;
    end case;
  end loop;

  return jsonb_build_object('ok', true, 'household_id', hid, 'switched_to', switched,
                            'added', added, 'bought', bought, 'removed', removed,
                            'purchases', purchased);
end $$;

-- =====================================================================
-- Rechte auf Funktionen
-- =====================================================================

revoke all on function public.create_household(text, text, text),
                       public.join_household(text, text, text),
                       public.add_bot_member(uuid, text, text),
                       public.create_link_code(uuid),
                       public.refresh_auto_list(uuid)
  from public, anon;
grant execute on function public.create_household(text, text, text),
                          public.join_household(text, text, text),
                          public.add_bot_member(uuid, text, text),
                          public.create_link_code(uuid),
                          public.refresh_auto_list(uuid)
  to authenticated, service_role;

revoke all on function public.bot_link(text, bigint),
                       public.bot_context(bigint),
                       public.bot_apply(bigint, jsonb)
  from public, anon, authenticated;
grant execute on function public.bot_link(text, bigint),
                          public.bot_context(bigint),
                          public.bot_apply(bigint, jsonb)
  to service_role;

revoke all on function private.list_entry_link_item(), private.list_entry_done(),
                       private.purchase_item_price() from public, anon, authenticated;

-- =====================================================================
-- Realtime: Änderungen live an die Apps schicken (RLS gilt auch hier)
-- =====================================================================

alter publication supabase_realtime add table public.list_entries, public.items,
                                              public.purchases, public.members;
