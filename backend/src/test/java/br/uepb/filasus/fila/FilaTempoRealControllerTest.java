package br.uepb.filasus.fila;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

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

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.paciente.Paciente;
import br.uepb.filasus.paciente.PacienteRepository;
import br.uepb.filasus.paciente.Prioridade;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/** Canal SSE da posição na fila (US-17 - SCRUM-192). Dados fictícios. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FilaTempoRealControllerTest {

    /** 12:00 UTC = 09:00 no horário da UBS. */
    private static final Instant AGORA = Instant.parse("2026-12-02T12:00:00Z");
    private static final LocalDate HOJE = LocalDate.of(2026, 12, 2);
    private static final String CPF = "52998224725";
    private static final String CPF_OUTRO = "11144477735";

    /** Relógio parado, para o teste não depender da hora em que o CI roda. */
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
    private ConfiguracaoServicoRepository configuracaoServicoRepository;

    @Autowired
    private SenhaRepository senhaRepository;

    @Autowired
    private FilaTempoRealService filaTempoRealService;

    private Usuario usuario;
    private Usuario outroUsuario;
    private Paciente paciente;
    private Paciente outroPaciente;
    private Servico clinico;

    @BeforeEach
    void criarPacientesEServico() {
        limparFila();
        usuario = usuarioRepository.save(new Usuario("Paciente Fictício", "paciente.sse@exemplo.test",
            protecaoCpf.hash(CPF), protecaoCpf.cifrar(CPF), "hash", Perfil.PACIENTE));
        paciente = pacienteComLogin(usuario, CPF);
        outroUsuario = usuarioRepository.save(new Usuario("Outro Paciente", "outro.sse@exemplo.test",
            protecaoCpf.hash(CPF_OUTRO), protecaoCpf.cifrar(CPF_OUTRO), "hash", Perfil.PACIENTE));
        outroPaciente = pacienteComLogin(outroUsuario, CPF_OUTRO);

        clinico = servicoRepository.save(new Servico("Clínico"));
        configuracaoServicoRepository.save(new ConfiguracaoServico(clinico,
            LocalTime.of(7, 0), LocalTime.of(17, 0), 40));
    }

    /** Apaga só o que o teste criou, para não atrapalhar a limpeza dos outros testes. */
    @AfterEach
    void limparDados() {
        limparFila();
        pacienteRepository.delete(paciente);
        pacienteRepository.delete(outroPaciente);
        usuarioRepository.delete(usuario);
        usuarioRepository.delete(outroUsuario);
    }

    private void limparFila() {
        senhaRepository.deleteAll();
        configuracaoServicoRepository.deleteAll();
        servicoRepository.deleteAll();
    }

    private Paciente pacienteComLogin(Usuario dono, String cpf) {
        Paciente novo = new Paciente(dono.getNome(), protecaoCpf.hash(cpf), protecaoCpf.cifrar(cpf),
            Prioridade.NENHUMA, AGORA);
        novo.setUsuario(dono);
        return pacienteRepository.save(novo);
    }

    private Senha senha(Paciente dono, int numero) {
        return senhaRepository.save(new Senha(clinico, dono, numero, HOJE, Prioridade.NENHUMA, AGORA));
    }

    private String token(Usuario quem) {
        return "Bearer " + jwtService.gerarToken(quem);
    }

    private MvcResult abrirCanal(Usuario quem, Senha senha) throws Exception {
        return mockMvc.perform(get("/api/paciente/senhas/{id}/eventos", senha.getId())
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", token(quem)))
            .andExpect(request().asyncStarted())
            .andReturn();
    }

    private static String eventos(MvcResult canal) throws Exception {
        return canal.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void aoAbrirOCanalOPacienteRecebeAPosicaoAtual() throws Exception {
        senha(outroPaciente, 1);
        Senha minha = senha(paciente, 2);

        MvcResult canal = abrirCanal(usuario, minha);

        assertThat(canal.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(eventos(canal))
            .contains("event:posicao")
            .contains("\"numero\":2")
            .contains("\"status\":\"AGUARDANDO\"")
            .contains("\"posicao\":2")
            .contains("\"pessoasAFrente\":1");
        assertThat(filaTempoRealService.conexoesAbertas(clinico.getId())).isEqualTo(1);
    }

    @Test
    void quandoQuemEstaNaFrenteSaiDaFilaAPosicaoNovaChegaPeloCanal() throws Exception {
        Senha daFrente = senha(outroPaciente, 1);
        Senha minha = senha(paciente, 2);
        MvcResult canal = abrirCanal(usuario, minha);

        mockMvc.perform(post("/api/paciente/senhas/{id}/cancelar", daFrente.getId())
                .header("Authorization", token(outroUsuario)))
            .andExpect(status().isOk());

        assertThat(eventos(canal))
            .contains("\"posicao\":1")
            .contains("\"pessoasAFrente\":0");
    }

    @Test
    void quandoASenhaSaiDaFilaOUltimoEventoTrazOStatusEOCanalFecha() throws Exception {
        Senha minha = senha(paciente, 1);
        MvcResult canal = abrirCanal(usuario, minha);

        mockMvc.perform(post("/api/paciente/senhas/{id}/cancelar", minha.getId())
                .header("Authorization", token(usuario)))
            .andExpect(status().isOk());

        assertThat(eventos(canal)).contains("\"status\":\"CANCELADA\"");
        assertThat(filaTempoRealService.conexoesAbertas(clinico.getId())).isZero();
    }

    @Test
    void pacienteNaoAcompanhaASenhaDeOutroPaciente() throws Exception {
        Senha minha = senha(paciente, 1);

        mockMvc.perform(get("/api/paciente/senhas/{id}/eventos", minha.getId())
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", token(outroUsuario)))
            .andExpect(status().isForbidden());
        assertThat(filaTempoRealService.conexoesAbertas(clinico.getId())).isZero();
    }

    @Test
    void senhaInexistenteResponde404() throws Exception {
        mockMvc.perform(get("/api/paciente/senhas/{id}/eventos", 999_999L)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", token(usuario)))
            .andExpect(status().isNotFound());
    }

    @Test
    void semLoginNaoAbreOCanal() throws Exception {
        Senha minha = senha(paciente, 1);

        mockMvc.perform(get("/api/paciente/senhas/{id}/eventos", minha.getId())
                .accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void heartbeatMantemOCanalVivo() throws Exception {
        Senha minha = senha(paciente, 1);
        MvcResult canal = abrirCanal(usuario, minha);

        filaTempoRealService.enviarHeartbeat();

        assertThat(eventos(canal)).contains(":ping");
        assertThat(filaTempoRealService.conexoesAbertas(clinico.getId())).isEqualTo(1);
    }
}
