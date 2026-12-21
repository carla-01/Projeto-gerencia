package br.uepb.filasus.auditoria;

import br.uepb.filasus.usuario.Perfil;

/** Opção do filtro por usuário (US20 - SCRUM-212). */
public record UsuarioDoLogResponse(Long id, String nome, Perfil perfil) {
}
