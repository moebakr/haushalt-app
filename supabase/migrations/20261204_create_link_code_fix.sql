-- 04.12.2026: Sicherheitslücke in create_link_code schließen (gefunden durch supabase/test_db.py, T27).
-- Bewohner ohne App haben user_id null. "m.user_id = auth.uid()" war dann null, die ganze Bedingung null,
-- und die Ausnahme wurde nie ausgelöst: Jeder angemeldete Nutzer konnte für fremde Bot-Bewohner einen
-- Telegram-Code erzeugen und darüber in deren Haushalt schreiben. schema.sql enthält die Korrektur schon.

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

revoke all on function public.create_link_code(uuid) from public, anon;
grant execute on function public.create_link_code(uuid) to authenticated, service_role;
