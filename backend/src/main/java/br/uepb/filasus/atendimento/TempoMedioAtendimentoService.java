package br.uepb.filasus.atendimento;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tempo médio de atendimento de um serviço (US-16 - SCRUM-196).
 *
 * É uma média móvel: conta só os últimos atendimentos finalizados hoje (JANELA), para a
 * estimativa acompanhar o ritmo atual da unidade. O tempo de cada um vai do início ao fim
 * gravados pela US-14.
 */
@Service
public class TempoMedioAtendimentoService {

    /** Quantos atendimentos finalizados, os mais recentes, entram na média. */
    static final int JANELA = 5;

    private final AtendimentoRepository atendimentoRepository;
    private final Clock clock;

    public TempoMedioAtendimentoService(AtendimentoRepository atendimentoRepository, Clock clock) {
        this.atendimentoRepository = atendimentoRepository;
        this.clock = clock;
    }

    /**
     * Tempo médio de atendimento do serviço hoje. Vazio quer dizer "sem histórico": nenhum
     * atendimento foi finalizado hoje, e quem chama não deve inventar um número.
     */
    @Transactional(readOnly = true)
    public Optional<Duration> tempoMedio(Long servicoId) {
        // Dia local da UBS: o Clock do projeto está no fuso da unidade (RelogioConfig).
        LocalDate hoje = LocalDate.now(clock);
        Instant inicioDoDia = hoje.atStartOfDay(clock.getZone()).toInstant();
        Instant fimDoDia = hoje.plusDays(1).atStartOfDay(clock.getZone()).toInstant();

        List<Atendimento> recentes = atendimentoRepository.finalizadosNoPeriodo(
            servicoId, inicioDoDia, fimDoDia, PageRequest.of(0, JANELA));
        if (recentes.isEmpty()) {
            return Optional.empty();
        }

        Duration total = Duration.ZERO;
        for (Atendimento atendimento : recentes) {
            total = total.plus(Duration.between(atendimento.getIniciadoEm(), atendimento.getFinalizadoEm()));
        }
        return Optional.of(total.dividedBy(recentes.size()));
    }
}
