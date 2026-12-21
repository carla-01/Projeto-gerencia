-- =====================================================================
-- FilaSUS - 07: log de auditoria só aceita inclusão
-- SCRUM-211 (US-20 Auditoria de acessos) · PostgreSQL 16
--
-- A tabela auditoria_acesso já é criada pelo 02. Este script faz o banco
-- recusar UPDATE, DELETE e TRUNCATE nela.
--
-- Só para bancos criados antes da SCRUM-211. Quem roda o 02 a partir de
-- agora já recebe os gatilhos e não precisa deste script.
--
-- Rodar conectado no banco filasus com o usuário filasus:
--     psql -U filasus -d filasus -f docs/devops/banco/07-auditoria-somente-inclusao.sql
--
-- Pode rodar de novo.
-- =====================================================================

BEGIN;

-- Quem tentar mudar ou apagar um registro do log recebe este erro.
CREATE OR REPLACE FUNCTION auditoria_somente_inclusao() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'O log de auditoria só aceita inclusão (US-20)';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS tg_auditoria_sem_alteracao ON auditoria_acesso;
CREATE TRIGGER tg_auditoria_sem_alteracao
    BEFORE UPDATE OR DELETE ON auditoria_acesso
    FOR EACH ROW EXECUTE FUNCTION auditoria_somente_inclusao();

DROP TRIGGER IF EXISTS tg_auditoria_sem_truncate ON auditoria_acesso;
CREATE TRIGGER tg_auditoria_sem_truncate
    BEFORE TRUNCATE ON auditoria_acesso
    FOR EACH STATEMENT EXECUTE FUNCTION auditoria_somente_inclusao();

COMMIT;
