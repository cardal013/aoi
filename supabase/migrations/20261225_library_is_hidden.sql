-- Aba Hidden da app: true = escondido, false = visível, null = a app ainda não disse.
alter table public.user_library add column if not exists is_hidden boolean;
