package br.uepb.filasus.atendimento;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Acesso à tabela "atendimento". */
public interface AtendimentoRepository extends JpaRepository<Atendimento, Long> {

    Optional<Atendimento> findBySenha_Id(Long senhaId);

    /**
     * Atendimentos do serviço finalizados no período [inicio, fim), do mais recente para o mais
     * antigo (US-16 - SCRUM-196). Atendimento em andamento não tem finalizado_em e fica de fora.
     */
    @Query("select a from Atendimento a where a.senha.servico.id = :servicoId "
        + "and a.finalizadoEm >= :inicio and a.finalizadoEm < :fim "
        + "order by a.finalizadoEm desc, a.id desc")
    List<Atendimento> finalizadosNoPeriodo(@Param("servicoId") Long servicoId, @Param("inicio") Instant inicio,
                                           @Param("fim") Instant fim, Pageable limite);
}
