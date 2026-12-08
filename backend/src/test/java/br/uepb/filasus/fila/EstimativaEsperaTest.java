package br.uepb.filasus.fila;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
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
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import br.uepb.filasus.atendimento.Atendimento;
import br.uepb.filasus.atendimento.AtendimentoRepository;
import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.paciente.Paciente;
import br.uepb.filasus.paciente.PacienteRepository;
import br.uepb.filasus.paciente.Prioridade;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/** Estimativa de espera junto com a posição (US-16 - SCRUM-189). Dados fictícios. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EstimativaEsperaTest {

    /** 18:00 UTC = 15:00 no horário da UBS. */
    private static final Instant AGORA = Instant.parse("2026-12-02T18:00:00Z");
    private static final LocalDate HOJE = LocalDate.of(2026, 12, 2);
    private static final String CPF = "52998224725";
    private static final String CPF_OUTRO = "11144477735";
    private static final String CPF_PROFISSIONAL = "39053344705";

    @TestConfiguration
    static class RelogioDeTesteConfig {

        @Bean
        @Primary
        Clock relogioDeTeste() {
            return Clock.fixed(AGORA, ZoneId.of("America/Fortaleza"));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ProtecaoCpf protecaoCpf;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private ServicoRepository servicoRepository;

    @Autowired
    private SenhaRepository senhaRepository;

    @Autowired
    private AtendimentoRepository atendimentoRepository;

    private final List<Senha> senhas = new ArrayList<>();
    private final List<Atendimento> atendimentos = new ArrayList<>();
    private Usuario usuario;
    private Usuario outroUsuario;
    private Usuario profissional;
    private Paciente paciente;
    private Paciente outroPaciente;
    private Servico clinico;

    @BeforeEach
    void criarDados() {
        usuario = usuario("paciente.estimativa@exemplo.test", CPF, Perfil.PACIENTE);
        outroUsuario = usuario("outro.estimativa@exemplo.test", CPF_OUTRO, Perfil.PACIENTE);
        profissional = usuario("profissional.estimativa@exemplo.test", CPF_PROFISSIONAL, Perfil.PROFISSIONAL);
        paciente = pacienteComLogin(usuario, CPF);
        outroPaciente = pacienteComLogin(outroUsuario, CPF_OUTRO);
        clinico = servicoRepository.save(new Servico("Clínico (estimativa)"));
    }

    /** Apaga só o que o teste criou, para não atrapalhar os outros testes. */
    @AfterEach
    void limparDados() {
        atendimentoRepository.deleteAll(atendimentos);
        senhaRepository.deleteAll(senhas);
        servicoRepository.delete(clinico);
        pacienteRepository.delete(paciente);
        pacienteRepository.delete(outroPaciente);
        usuarioRepository.delete(usuario);
        usuarioRepository.delete(outroUsuario);
        usuarioRepository.delete(profissional);
    }

    private Usuario usuario(String email, String cpf, Perfil perfil) {
        return usuarioRepository.save(new Usuario("Pessoa Fictícia", email, protecaoCpf.hash(cpf),
            protecaoCpf.cifrar(cpf), "hash", perfil));
    }

    private Paciente pacienteComLogin(Usuario dono, String cpf) {
        Paciente novo = new Paciente(dono.getNome(), protecaoCpf.hash(cpf), protecaoCpf.cifrar(cpf),
            Prioridade.NENHUMA, AGORA);
        novo.setUsuario(dono);
        return pacienteRepository.save(novo);
    }

    private Senha senha(Paciente dono, StatusSenha situacao) {
        Senha nova = new Senha(clinico, dono, senhas.size() + 1, HOJE, Prioridade.NENHUMA, AGORA);
        nova.setStatus(situacao);
        Senha salva = senhaRepository.save(nova);
        senhas.add(salva);
        return salva;
    }

    /** Um atendimento do serviço finalizado hoje, com a duração informada. */
    private void atendimentoFinalizado(Duration duracao) {
        Instant fim = AGORA.minus(Duration.ofHours(1));
        Atendimento atendimento = new Atendimento(senha(outroPaciente, StatusSenha.ATENDIDA), profissional,
            fim.minus(duracao));
        atendimento.setFinalizadoEm(fim);
        atendimentos.add(atendimentoRepository.save(atendimento));
    }

    private String token(Usuario quem) {
        return "Bearer " + jwtService.gerarToken(quem);
    }

    @Test
    void estimativaEPessoasNaFrenteVezesOTempoMedio() throws Exception {
        atendimentoFinalizado(Duration.ofMinutes(10));
        senha(outroPaciente, StatusSenha.AGUARDANDO);
        senha(outroPaciente, StatusSenha.PRESENTE);
        senha(paciente, StatusSenha.AGUARDANDO);

        mockMvc.perform(get("/api/paciente/senhas").header("Authorization", token(usuario)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].pessoasAFrente").value(2))
            .andExpect(jsonPath("$[0].estimativaMinutos").value(20));
    }

    @Test
    void arredondaOsMinutosParaCima() throws Exception {
        atendimentoFinalizado(Duration.ofSeconds(90));
        senha(outroPaciente, StatusSenha.AGUARDANDO);
        senha(paciente, StatusSenha.AGUARDANDO);

        mockMvc.perform(get("/api/paciente/senhas").header("Authorization", token(usuario)))
            .andExpect(jsonPath("$[0].estimativaMinutos").value(2));
    }

    @Test
    void semHistoricoHojeAEstimativaVemVazia() throws Exception {
        senha(outroPaciente, StatusSenha.AGUARDANDO);
        senha(paciente, StatusSenha.AGUARDANDO);

        mockMvc.perform(get("/api/paciente/senhas").header("Authorization", token(usuario)))
            .andExpect(jsonPath("$[0].estimativaMinutos").value(nullValue()));
    }

    @Test
    void senhaChamadaNaoRecebeEstimativa() throws Exception {
        atendimentoFinalizado(Duration.ofMinutes(10));
        senha(paciente, StatusSenha.CHAMADA);

        mockMvc.perform(get("/api/paciente/senhas").header("Authorization", token(usuario)))
            .andExpect(jsonPath("$[0].status").value("CHAMADA"))
            .andExpect(jsonPath("$[0].estimativaMinutos").value(nullValue()));
    }

    @Test
    void pacienteSemSenhaAtivaNaoRecebeEstimativa() throws Exception {
        atendimentoFinalizado(Duration.ofMinutes(10));

        mockMvc.perform(get("/api/paciente/senhas").header("Authorization", token(usuario)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void aEstimativaVaiNoEventoDoCanalEMudaComAFila() throws Exception {
        atendimentoFinalizado(Duration.ofMinutes(10));
        Senha daFrente = senha(outroPaciente, StatusSenha.AGUARDANDO);
        Senha minha = senha(paciente, StatusSenha.AGUARDANDO);

        MvcResult canal = mockMvc.perform(get("/api/paciente/senhas/{id}/eventos", minha.getId())
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", token(usuario)))
            .andExpect(request().asyncStarted())
            .andReturn();
        assertThat(canal.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .contains("\"estimativaMinutos\":10");

        mockMvc.perform(post("/api/paciente/senhas/{id}/cancelar", daFrente.getId())
                .header("Authorization", token(outroUsuario)))
            .andExpect(status().isOk());

        assertThat(canal.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .contains("\"estimativaMinutos\":0");
        // Fecha o canal deste teste: a senha sai da fila.
        mockMvc.perform(post("/api/paciente/senhas/{id}/cancelar", minha.getId())
                .header("Authorization", token(usuario)))
            .andExpect(status().isOk());
    }
}
