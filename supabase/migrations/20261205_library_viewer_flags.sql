-- Modo de leitura e orientação de cada manga (Manga.viewerFlags da app), para voltar a aparecer noutro telemóvel.
-- null ou 0 = predefinição da app.
alter table user_library add column if not exists viewer_flags integer;
