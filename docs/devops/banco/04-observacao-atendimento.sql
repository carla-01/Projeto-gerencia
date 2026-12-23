-- =====================================================================
-- FilaSUS - 04: observação curta do atendimento com até 500 caracteres
-- SCRUM-186 (US-15) · PostgreSQL 16
--
-- Só para bancos criados antes da SCRUM-186, em que a coluna
-- atendimento.observacao foi criada com VARCHAR(255). Quem roda o 02 a
-- partir de agora já recebe VARCHAR(500) e não precisa deste script.
--
-- Rodar conectado no banco filasus com o usuário filasus:
--     psql -U filasus -d filasus -f docs/devops/banco/04-observacao-atendimento.sql
--
-- Pode rodar de novo: aumentar o tamanho não apaga nem muda os dados.
-- O Hibernate (ddl-auto=update) não aumenta colunas que já existem; por
-- isso este script é necessário.
-- =====================================================================

BEGIN;

ALTER TABLE atendimento ALTER COLUMN observacao TYPE VARCHAR(500);

COMMIT;
