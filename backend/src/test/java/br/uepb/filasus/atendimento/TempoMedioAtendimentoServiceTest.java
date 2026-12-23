package br.uepb.filasus.atendimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

/** Cálculo do tempo médio de atendimento (US-16 - SCRUM-196). */
@ExtendWith(MockitoExtension.class)
class TempoMedioAtendimentoServiceTest {

    /** 02:00 UTC do dia 3 ainda é 23:00 do dia 2 no horário da UBS. */
    private static final Clock RELOGIO =
        Clock.fixed(Instant.parse("2026-12-03T02:00:00Z"), ZoneId.of("America/Fortaleza"));

    private static final Instant INICIO = Instant.parse("2026-12-02T12:00:00Z");
    private static final Long SERVICO = 1L;

    @Mock
    private AtendimentoRepository atendimentoRepository;

    private TempoMedioAtendimentoService servico;

    @BeforeEach
    void criarServico() {
        servico = new TempoMedioAtendimentoService(atendimentoRepository, RELOGIO);
    }

    private static Atendimento comDuracao(Duration duracao) {
        Atendimento atendimento = new Atendimento(null, null, INICIO);
        atendimento.setFinalizadoEm(INICIO.plus(duracao));
        return atendimento;
    }

    private void finalizadosHoje(Atendimento... atendimentos) {
        when(atendimentoRepository.finalizadosNoPeriodo(any(), any(), any(), any()))
            .thenReturn(List.of(atendimentos));
    }

    @Test
    void semAtendimentoFinalizadoHojeNaoHaHistorico() {
        finalizadosHoje();

        assertThat(servico.tempoMedio(SERVICO)).isEmpty();
    }

    @Test
    void comUmAtendimentoAMediaEAPropriaDuracao() {
        finalizadosHoje(comDuracao(Duration.ofMinutes(12)));

        assertThat(servico.tempoMedio(SERVICO)).contains(Duration.ofMinutes(12));
    }

    @Test
    void tiraAMediaDasDuracoesSemArredondarParaMinutos() {
        finalizadosHoje(comDuracao(Duration.ofMinutes(10)), comDuracao(Duration.ofMinutes(15)));

        assertThat(servico.tempoMedio(SERVICO)).contains(Duration.ofSeconds(750));
    }

    @Test
    void buscaOsUltimosFinalizadosNoDiaDaUbs() {
        finalizadosHoje();

        servico.tempoMedio(SERVICO);

        verify(atendimentoRepository).finalizadosNoPeriodo(
            SERVICO,
            Instant.parse("2026-12-02T03:00:00Z"),
            Instant.parse("2026-12-03T03:00:00Z"),
            PageRequest.of(0, TempoMedioAtendimentoService.JANELA));
    }
}
