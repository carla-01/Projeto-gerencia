-- =====================================================================
-- FilaSUS - 06: contagem de chamadas da senha
-- SCRUM-215 (US-12 Remover faltosos) · PostgreSQL 16
--
-- A senha passa a contar quantas vezes o profissional a chamou
-- (senha.quantidade_chamadas): 1 na primeira chamada e mais 1 a cada
-- "chamar novamente". Com 3 chamadas sem o paciente aparecer, a recepção
-- marca a senha como FALTOSO e ela sai da fila.
--
-- Só para bancos criados antes da SCRUM-215. Quem roda o 02 a partir de
-- agora já recebe a coluna e não precisa deste script.
--
-- Rodar conectado no banco filasus com o usuário filasus:
--     psql -U filasus -d filasus -f docs/devops/banco/06-contagem-de-chamadas.sql
--
-- Pode rodar de novo: cada passo confere se já foi feito (o Hibernate, com
-- ddl-auto=update, também cria a coluna com este mesmo nome e padrão).
-- As senhas que já tinham sido chamadas antes deste script ficam com 1.
-- =====================================================================

BEGIN;

ALTER TABLE senha ADD COLUMN IF NOT EXISTS quantidade_chamadas INTEGER NOT NULL DEFAULT 0;

UPDATE senha SET quantidade_chamadas = 1
 WHERE chamada_em IS NOT NULL AND quantidade_chamadas = 0;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_senha_quantidade_chamadas') THEN
        ALTER TABLE senha
            ADD CONSTRAINT ck_senha_quantidade_chamadas CHECK (quantidade_chamadas BETWEEN 0 AND 3);
    END IF;
END $$;

COMMIT;
