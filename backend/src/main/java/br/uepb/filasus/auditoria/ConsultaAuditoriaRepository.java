package br.uepb.filasus.auditoria;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Leitura do log (US20 - SCRUM-212). Só tem consultas: nada aqui altera nem apaga. */
public interface ConsultaAuditoriaRepository extends Repository<RegistroAuditoria, Long> {

    /** Registros do período [de, ate), do mais novo para o mais antigo. */
    @Query("select r from RegistroAuditoria r where r.ocorridoEm >= :de and r.ocorridoEm < :ate "
        + "order by r.ocorridoEm desc, r.id desc")
    List<RegistroAuditoria> doPeriodo(@Param("de") Instant de, @Param("ate") Instant ate, Pageable limite);

    @Query("select r from RegistroAuditoria r where r.ocorridoEm >= :de and r.ocorridoEm < :ate "
        + "and r.usuarioId = :usuarioId order by r.ocorridoEm desc, r.id desc")
    List<RegistroAuditoria> doPeriodoEDoUsuario(@Param("de") Instant de, @Param("ate") Instant ate,
                                                @Param("usuarioId") Long usuarioId, Pageable limite);

    /** Ids de quem aparece no log, para o filtro por usuário. */
    @Query("select distinct r.usuarioId from RegistroAuditoria r")
    List<Long> usuariosComRegistro();
}
