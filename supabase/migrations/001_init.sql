-- Optional Supabase PostgreSQL Migration Reference for «المفكرة»
-- Note: The live Android app currently uses auto-provisioned Firebase Firestore + Google Sign-In.
-- Apply this migration if you later choose to migrate the backend to Supabase (RLS + Private Storage).

create extension if not exists "pgcrypto";

-- 1. Profiles (visible strictly to owner and single paired partner)
create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null check (char_length(display_name) between 1 and 60),
  username text not null unique check (username ~ '^[a-z0-9_]{3,24}$'),
  bio text default '' check (char_length(bio) <= 200),
  avatar_path text,
  public_key_base64 text not null,
  key_fingerprint text not null,
  online_status text not null default 'offline' check (online_status in ('online', 'offline')),
  last_seen_at timestamptz default now(),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- 2. Private 2-user pair lock
create table if not exists public.private_pairs (
  id uuid primary key default gen_random_uuid(),
  user_a uuid not null references public.profiles(id) on delete cascade,
  user_b uuid not null references public.profiles(id) on delete cascade,
  status text not null default 'active' check (status in ('active', 'unlinked')),
  blocked_by uuid[] not null default '{}',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (user_a <> user_b)
);

-- 3. Single-use expiring invitations
create table if not exists public.invitations (
  code text primary key check (code ~ '^[A-Z0-9]{12,24}$'),
  creator_uid uuid not null references public.profiles(id) on delete cascade,
  status text not null default 'active' check (status in ('active', 'used', 'revoked')),
  used_by_uid uuid references public.profiles(id) on delete set null,
  pair_id uuid references public.private_pairs(id) on delete set null,
  expires_at timestamptz not null,
  created_at timestamptz not null default now()
);

-- 4. End-to-End Encrypted Messages (no plaintext stored)
create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  pair_id uuid not null references public.private_pairs(id) on delete cascade,
  sender_uid uuid not null references public.profiles(id) on delete cascade,
  recipient_uid uuid not null references public.profiles(id) on delete cascade,
  message_type text not null check (message_type in ('text', 'image', 'file', 'voice')),
  ciphertext_base64 text not null,
  iv_base64 text not null,
  status text not null default 'sent' check (status in ('sent', 'delivered', 'read')),
  edited boolean not null default false,
  deleted boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Enable Row Level Security (RLS)
alter table public.profiles enable row level security;
alter table public.private_pairs enable row level security;
alter table public.invitations enable row level security;
alter table public.messages enable row level security;

-- Profiles policies: owner or active paired partner ONLY (no public user discovery)
create policy "profiles_select_self_or_partner" on public.profiles
  for select using (
    id = auth.uid() or exists (
      select 1 from public.private_pairs p
      where p.status = 'active'
        and ((p.user_a = auth.uid() and p.user_b = profiles.id)
          or (p.user_b = auth.uid() and p.user_a = profiles.id))
    )
  );

create policy "profiles_insert_self" on public.profiles
  for insert with check (id = auth.uid());

create policy "profiles_update_self" on public.profiles
  for update using (id = auth.uid());

-- Private pairs policies
create policy "pairs_select_member" on public.private_pairs
  for select using (auth.uid() = user_a or auth.uid() = user_b);

create policy "pairs_update_member" on public.private_pairs
  for update using (auth.uid() = user_a or auth.uid() = user_b);

-- Messages policies: strict membership & server-side block enforcement
create policy "messages_select_member" on public.messages
  for select using (
    exists (
      select 1 from public.private_pairs p
      where p.id = messages.pair_id
        and (p.user_a = auth.uid() or p.user_b = auth.uid())
    )
  );

create policy "messages_insert_unblocked" on public.messages
  for insert with check (
    sender_uid = auth.uid() and exists (
      select 1 from public.private_pairs p
      where p.id = messages.pair_id
        and p.status = 'active'
        and cardinality(p.blocked_by) = 0
        and ((p.user_a = sender_uid and p.user_b = recipient_uid)
          or (p.user_b = sender_uid and p.user_a = recipient_uid))
    )
  );

create policy "messages_update_sender_or_receipt" on public.messages
  for update using (sender_uid = auth.uid() or recipient_uid = auth.uid());

-- Private storage bucket for encrypted attachments (images, files, voice)
insert into storage.buckets (id, name, public)
values ('private_attachments', 'private_attachments', false)
on conflict (id) do nothing;
