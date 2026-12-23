-- =====================================================================
-- FilaSUS - apaga os dados fictícios dos testes de carga (SCRUM-62 e SCRUM-60)
-- Remove só as contas com e-mail carga.*@exemplo.test (pacientes, e o gestor, o
-- profissional e a recepcionista do teste de tempo real), o que aponta para elas e o
-- serviço "Teste de Carga" criado para os testes.
-- Rodar depois da conferência, no banco filasus:
--     psql -U filasus -d filasus -f docs/qa/carga/limpar-dados-de-carga.sql
-- Tudo numa transação: se der erro no meio, nada é apagado.
-- =====================================================================

BEGIN;

CREATE TEMP TABLE pacientes_da_carga ON COMMIT DROP AS
SELECT id AS paciente_id, usuario_id
FROM paciente
WHERE email LIKE 'carga.%@exemplo.test';

-- Todas as contas do teste, com ou sem cadastro de paciente (funcionários não têm).
CREATE TEMP TABLE usuarios_da_carga ON COMMIT DROP AS
SELECT id AS usuario_id
FROM usuario
WHERE email LIKE 'carga.%@exemplo.test';

CREATE TEMP TABLE senhas_da_carga ON COMMIT DROP AS
SELECT id AS senha_id
FROM senha
WHERE paciente_id IN (SELECT paciente_id FROM pacientes_da_carga);

DELETE FROM notificacao_email WHERE senha_id IN (SELECT senha_id FROM senhas_da_carga);
DELETE FROM atendimento
WHERE senha_id IN (SELECT senha_id FROM senhas_da_carga)
   OR profissional_id IN (SELECT usuario_id FROM usuarios_da_carga);
DELETE FROM senha WHERE id IN (SELECT senha_id FROM senhas_da_carga);
DELETE FROM consentimento WHERE paciente_id IN (SELECT paciente_id FROM pacientes_da_carga);
DELETE FROM auditoria_acesso
WHERE paciente_id IN (SELECT paciente_id FROM pacientes_da_carga)
   OR usuario_id IN (SELECT usuario_id FROM usuarios_da_carga);
DELETE FROM paciente WHERE id IN (SELECT paciente_id FROM pacientes_da_carga);
DELETE FROM profissional_servico WHERE usuario_id IN (SELECT usuario_id FROM usuarios_da_carga);
DELETE FROM usuario WHERE id IN (SELECT usuario_id FROM usuarios_da_carga);

-- Serviço do teste: só sai se não sobrou senha nem profissional de fora do teste nele.
DELETE FROM configuracao_servico
WHERE servico_id IN (SELECT id FROM servico WHERE nome = 'Teste de Carga')
  AND NOT EXISTS (SELECT 1 FROM senha s JOIN servico v ON v.id = s.servico_id WHERE v.nome = 'Teste de Carga')
  AND NOT EXISTS (SELECT 1 FROM profissional_servico p JOIN servico v ON v.id = p.servico_id WHERE v.nome = 'Teste de Carga');
DELETE FROM servico
WHERE nome = 'Teste de Carga'
  AND NOT EXISTS (SELECT 1 FROM senha s JOIN servico v ON v.id = s.servico_id WHERE v.nome = 'Teste de Carga')
  AND NOT EXISTS (SELECT 1 FROM profissional_servico p JOIN servico v ON v.id = p.servico_id WHERE v.nome = 'Teste de Carga');

COMMIT;
