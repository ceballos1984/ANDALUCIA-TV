-- ANDALUCÍA TV: soporte para listas M3U y Xtream Codes.
-- Migración aditiva: conserva las listas M3U existentes.
alter table public.playlists
  add column if not exists playlist_type text not null default 'm3u',
  add column if not exists xtream_server text,
  add column if not exists xtream_username text,
  add column if not exists xtream_password text,
  add column if not exists is_default boolean not null default false;

alter table public.playlists
  drop constraint if exists playlists_playlist_type_check;

alter table public.playlists
  add constraint playlists_playlist_type_check
  check (playlist_type in ('m3u', 'xtream'));

create index if not exists playlists_device_default_idx
  on public.playlists (device_id, is_default)
  where active = true;
