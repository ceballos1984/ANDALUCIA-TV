-- Campos adicionales para administrar dispositivos desde la web.
-- Trial es permanente: no se añade fecha de caducidad.
alter table public.devices
  add column if not exists username text not null default '',
  add column if not exists dns text not null default '',
  add column if not exists is_trial boolean not null default false;

create index if not exists devices_owner_created_idx
  on public.devices (owner_id, created_at desc);
