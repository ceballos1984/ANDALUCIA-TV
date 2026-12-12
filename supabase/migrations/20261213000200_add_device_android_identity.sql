-- Vincula la instalación Android con el dispositivo registrado para recuperar sus códigos tras reinstalar.
alter table public.devices
  add column if not exists android_id_hash text;

create unique index if not exists devices_android_id_hash_uidx
  on public.devices (android_id_hash)
  where android_id_hash is not null;

notify pgrst, 'reload schema';
