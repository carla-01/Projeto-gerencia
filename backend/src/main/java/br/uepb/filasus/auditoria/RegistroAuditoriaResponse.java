package br.uepb.filasus.auditoria;

import java.time.Instant;

import br.uepb.filasus.usuario.Perfil;

/**
 * Uma linha do log (US20 - SCRUM-212): quem, quando, o que fez e em qual paciente. Do
 * paciente vai só o número: a consulta do log não precisa mostrar os dados dele.
 */
public record RegistroAuditoriaResponse(Long id, Long usuarioId, String usuario, Perfil perfil,
                                        Instant ocorridoEm, AcaoAuditada acao, Long pacienteId) {
}
