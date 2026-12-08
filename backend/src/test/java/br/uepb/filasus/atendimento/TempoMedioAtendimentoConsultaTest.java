package br.uepb.filasus.atendimento;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

import br.uepb.filasus.fila.Senha;
import br.uepb.filasus.fila.SenhaRepository;
import br.uepb.filasus.fila.Servico;
import br.uepb.filasus.fila.ServicoRepository;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.paciente.Paciente;
import br.uepb.filasus.paciente.PacienteRepository;
import br.uepb.filasus.paciente.Prioridade;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/**
 * Tempo médio de atendimento com o banco (US-16 - SCRUM-196): confere quais atendimentos
 * entram na média. Dados fictícios.
 */
@SpringBootTest
@ActiveProfiles("test")
class TempoMedioAtendimentoConsultaTest {

    /** 18:00 UTC = 15:00 no horário da UBS. */
    private static final Instant AGORA = Instant.parse("2026-12-02T18:00:00Z");
    private static final String CPF = "52998224725";
    private static final String CPF_PROFISSIONAL = "11144477735";

    @TestConfiguration
    static class RelogioDeTesteConfig {

        @Bean
        @Primary
        Clock relogioDeTeste() {
            return Clock.fixed(AGORA, ZoneId.of("America/Fortaleza"));
        }
    }

    @Autowired
    private TempoMedioAtendimentoService tempoMedioService;

    @Autowired
    private AtendimentoRepository atendimentoRepository;

    @Autowired
    private SenhaRepository senhaRepository;

    @Autowired
    private ServicoRepository servicoRepository;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private ProtecaoCpf protecaoCpf;

    private final List<Atendimento> atendimentos = new ArrayList<>();
    private final List<Senha> senhas = new ArrayList<>();
    private Servico clinico;
    private Servico odontologia;
    private Paciente paciente;
    private Usuario profissional;

    @BeforeEach
    void criarDados() {
        clinico = servicoRepository.save(new Servico("Clínico (tempo médio)"));
        odontologia = servicoRepository.save(new Servico("Odontologia (tempo médio)"));
        paciente = pacienteRepository.save(new Paciente("Paciente Fictício", protecaoCpf.hash(CPF),
            protecaoCpf.cifrar(CPF), Prioridade.NENHUMA, AGORA));
        profissional = usuarioRepository.save(new Usuario("Profissional Fictício", "tempo.medio@exemplo.test",
            protecaoCpf.hash(CPF_PROFISSIONAL), protecaoCpf.cifrar(CPF_PROFISSIONAL), "hash", Perfil.PROFISSIONAL));
    }

    /** Apaga só o que o teste criou, para não atrapalhar os outros testes. */
    @AfterEach
    void limparDados() {
        atendimentoRepository.deleteAll(atendimentos);
        senhaRepository.deleteAll(senhas);
        servicoRepository.delete(clinico);
        servicoRepository.delete(odontologia);
        pacienteRepository.delete(paciente);
        usuarioRepository.delete(profissional);
    }

    /** Atendimento do serviço que terminou em fim (nulo = ainda em andamento) e durou os minutos dados. */
    private void atendimento(Servico servico, String fim, int minutos) {
        Instant finalizadoEm = fim == null ? null : Instant.parse(fim);
        Instant iniciadoEm = (finalizadoEm == null ? AGORA : finalizadoEm).minus(Duration.ofMinutes(minutos));
        LocalDate dia = LocalDate.ofInstant(iniciadoEm, ZoneId.of("America/Fortaleza"));
        Senha senha = senhaRepository.save(
            new Senha(servico, paciente, senhas.size() + 1, dia, Prioridade.NENHUMA, iniciadoEm));
        senhas.add(senha);
        Atendimento novo = new Atendimento(senha, profissional, iniciadoEm);
        novo.setFinalizadoEm(finalizadoEm);
        atendimentos.add(atendimentoRepository.save(novo));
    }

    @Test
    void usaSoOsAtendimentosFinalizadosHojeDoProprioServico() {
        atendimento(clinico, "2026-12-02T13:00:00Z", 10);
        atendimento(clinico, "2026-12-02T14:00:00Z", 20);
        atendimento(clinico, "2026-12-01T14:00:00Z", 90);
        atendimento(clinico, null, 45);
        atendimento(odontologia, "2026-12-02T14:00:00Z", 60);

        assertThat(tempoMedioService.tempoMedio(clinico.getId())).contains(Duration.ofMinutes(15));
        assertThat(tempoMedioService.tempoMedio(odontologia.getId())).contains(Duration.ofMinutes(60));
    }

    @Test
    void aMediaEMovelEIgnoraOsMaisAntigosQueAJanela() {
        // O primeiro do dia, bem mais demorado, sai da média quando entram outros cinco.
        atendimento(clinico, "2026-12-02T11:00:00Z", 60);
        for (int hora = 12; hora <= 16; hora++) {
            atendimento(clinico, "2026-12-02T" + hora + ":00:00Z", 10);
        }

        assertThat(tempoMedioService.tempoMedio(clinico.getId())).contains(Duration.ofMinutes(10));
    }

    @Test
    void semAtendimentoFinalizadoHojeNaoHaHistorico() {
        atendimento(clinico, "2026-12-01T14:00:00Z", 10);
        atendimento(clinico, null, 5);

        assertThat(tempoMedioService.tempoMedio(clinico.getId())).isEmpty();
    }
}
