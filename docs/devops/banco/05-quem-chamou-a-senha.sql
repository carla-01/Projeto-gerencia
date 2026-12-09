-- =====================================================================
-- FilaSUS - 05: quem chamou a senha
-- SCRUM-178 (bug: senha presa em CHAMADA ou EM_ATENDIMENTO) · PostgreSQL 16
--
-- A senha passa a guardar o profissional que a chamou (senha.chamada_por).
-- Com isso a tela do profissional recupera o paciente chamado em qualquer
-- computador, e o "Chamar próximo" só libera depois de ele iniciar ou
-- finalizar o atendimento pendente.
--
-- Só para bancos criados antes da SCRUM-178. Quem roda o 02 a partir de
-- agora já recebe a coluna, a chave e o índice e não precisa deste script.
--
-- Rodar conectado no banco filasus com o usuário filasus:
--     psql -U filasus -d filasus -f docs/devops/banco/05-quem-chamou-a-senha.sql
--
-- Pode rodar de novo: cada passo confere se já foi feito (o Hibernate, com
-- ddl-auto=update, também cria a coluna e a chave com estes mesmos nomes).
-- As senhas chamadas antes deste script ficam com chamada_por nulo; como
-- a fila é do dia, isso só afeta as senhas de hoje que já estavam presas.
-- =====================================================================

BEGIN;

ALTER TABLE senha ADD COLUMN IF NOT EXISTS chamada_por BIGINT;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_senha_chamada_por') THEN
        ALTER TABLE senha
            ADD CONSTRAINT fk_senha_chamada_por FOREIGN KEY (chamada_por) REFERENCES usuario (id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS ix_senha_chamada_por ON senha (chamada_por, data_ref);

COMMIT;
