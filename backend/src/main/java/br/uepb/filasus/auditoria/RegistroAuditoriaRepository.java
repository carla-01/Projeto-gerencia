package br.uepb.filasus.auditoria;

import org.springframework.data.repository.Repository;

/**
 * Gravação do log (US20). Estende só Repository, e não JpaRepository, para a aplicação não
 * ter nenhum método que apague ou altere um registro.
 */
public interface RegistroAuditoriaRepository extends Repository<RegistroAuditoria, Long> {

    RegistroAuditoria save(RegistroAuditoria registro);
}
