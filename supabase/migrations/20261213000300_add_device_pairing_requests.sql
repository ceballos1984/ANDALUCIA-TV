create table if not exists public.device_pairing_requests (
  id uuid primary key default gen_random_uuid(),
  android_id_hash text not null unique,
  pairing_code_hash text not null,
  expires_at timestamptz not null,
  created_at timestamptz not null default now()
);
alter table public.device_pairing_requests enable row level security;
revoke all on public.device_pairing_requests from anon, authenticated;
grant all on public.device_pairing_requests to service_role;
