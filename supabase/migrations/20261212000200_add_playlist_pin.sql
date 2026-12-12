-- PIN opcional para proteger el acceso a una playlist desde ANDALUCÍA TV.
alter table public.playlists add column if not exists pin_hash text;
