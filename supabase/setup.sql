-- Tutti Frutty TV: pegar completo en Supabase > SQL Editor > Run

create table if not exists public.media_items (
  id            uuid primary key default gen_random_uuid(),
  type          text not null check (type in ('video','image')),
  storage_path  text not null,
  title         text,
  duration_sec  int  not null default 10,   -- solo para imágenes
  position      int  not null default 0,
  active        boolean not null default true,
  created_at    timestamptz not null default now()
);

alter table public.media_items enable row level security;

-- Las TVs (anon) solo leen lo activo
drop policy if exists "tv lee activos" on public.media_items;
create policy "tv lee activos" on public.media_items
  for select to anon using (active);

-- Tú (usuario logueado) controlas todo
drop policy if exists "admin todo" on public.media_items;
create policy "admin todo" on public.media_items
  for all to authenticated using (true) with check (true);

-- Bucket público para los archivos
insert into storage.buckets (id, name, public)
values ('media', 'media', true)
on conflict (id) do update set public = true;

drop policy if exists "admin lee media" on storage.objects;
create policy "admin lee media" on storage.objects
  for select to authenticated using (bucket_id = 'media');

drop policy if exists "admin sube media" on storage.objects;
create policy "admin sube media" on storage.objects
  for insert to authenticated with check (bucket_id = 'media');

drop policy if exists "admin borra media" on storage.objects;
create policy "admin borra media" on storage.objects
  for delete to authenticated using (bucket_id = 'media');

-- Cada contenido va a la pantalla 1, la 2 o a ambas
alter table public.media_items
  add column if not exists screen text not null default '1'
  check (screen in ('1','2','ambas'));
