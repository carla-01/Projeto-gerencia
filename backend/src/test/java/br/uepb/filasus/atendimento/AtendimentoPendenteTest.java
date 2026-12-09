package br.uepb.filasus.atendimento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.fila.Senha;
import br.uepb.filasus.fila.SenhaRepository;
import br.uepb.filasus.fila.Servico;
import br.uepb.filasus.fila.ServicoRepository;
import br.uepb.filasus.fila.StatusSenha;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.paciente.Paciente;
import br.uepb.filasus.paciente.PacienteRepository;
import br.uepb.filasus.paciente.Prioridade;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/**
 * Senha presa em CHAMADA ou EM_ATENDIMENTO (SCRUM-178).
 *
 * A senha guarda quem chamou; o GET /api/profissional/atendimentos/pendente devolve o paciente
 * que o profissional ainda não finalizou, em qualquer computador (CT-US14-03), e o "Chamar
 * próximo" recusa enquanto houver um (CT-US14-04). Cada chamada usa um token novo, como um
 * login em outro computador: nada da tela anterior é reaproveitado. Dados fictícios.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AtendimentoPendenteTest {

    /** 12:00 UTC = 09:00 no horário da UBS. */
    private static final Instant AGORA = Instant.parse("2026-12-08T12:00:00Z");
    private static final LocalDate HOJE = LocalDate.of(2026, 12, 8);
    private static final String MENSAGEM_PENDENTE = "Você ainda não finalizou o atendimento da senha 001. "
        + "Inicie ou finalize esse atendimento antes de chamar o próximo";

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

    private final List<Paciente> pacientes = new ArrayList<>();
    private Usuario profissional;
    private Usuario colega;
    private Usuario recepcionista;
    private Servico clinico;

    @BeforeEach
    void criarDados() {
        limparFila();
        clinico = servicoRepository.save(new Servico("Clínico"));
        profissional = profissionalDoClinico("Profissional Fictício", "profissional.pendente@exemplo.test",
            "cpf-profissional-pendente", "11144477735");
        colega = profissionalDoClinico("Colega Fictícia", "colega.pendente@exemplo.test",
            "cpf-colega-pendente", "12345678909");
        recepcionista = usuarioRepository.save(new Usuario("Recepcionista Fictícia",
            "recepcao.pendente@exemplo.test", protecaoCpf.hash("cpf-recepcao-pendente"),
            protecaoCpf.cifrar("39053344705"), "hash", Perfil.RECEPCIONISTA));
    }

    /**
     * Apaga só o que o teste criou. O atendimento sai antes da senha, a senha antes dos usuários e
     * os profissionais antes do serviço (o setor deles aponta para o serviço).
     */
    @AfterEach
    void limparDados() {
        atendimentoRepository.deleteAll();
        senhaRepository.deleteAll();
        usuarioRepository.delete(profissional);
        usuarioRepository.delete(colega);
        usuarioRepository.delete(recepcionista);
        for (Paciente paciente : pacientes) {
            pacienteRepository.delete(paciente);
        }
        pacientes.clear();
        servicoRepository.deleteAll();
    }

    private void limparFila() {
        atendimentoRepository.deleteAll();
        senhaRepository.deleteAll();
        servicoRepository.deleteAll();
    }

    private Usuario profissionalDoClinico(String nome, String email, String chave, String cpf) {
        Usuario novo = new Usuario(nome, email, protecaoCpf.hash(chave), protecaoCpf.cifrar(cpf), "hash",
            Perfil.PROFISSIONAL);
        novo.getSetores().add(clinico);
        return usuarioRepository.save(novo);
    }

    /** Senha de hoje com check-in feito, pronta para ser chamada. */
    private Senha presente(int numero) {
        return senhaDoDia(numero, HOJE);
    }

    private Senha senhaDoDia(int numero, LocalDate dia) {
        Paciente paciente = pacienteRepository.save(new Paciente("Paciente " + numero,
            protecaoCpf.hash("paciente-pendente-" + pacientes.size()), protecaoCpf.cifrar("52998224725"),
            Prioridade.NENHUMA, AGORA));
        pacientes.add(paciente);
        Senha senha = new Senha(clinico, paciente, numero, dia, Prioridade.NENHUMA, AGORA);
        senha.setStatus(StatusSenha.PRESENTE);
        senha.setCheckinEm(AGORA);
        return senhaRepository.save(senha);
    }

    private ResultActions chamarProximo(Usuario quem) throws Exception {
        return mockMvc.perform(post("/api/profissional/chamadas")
            .header("Authorization", "Bearer " + jwtService.gerarToken(quem)));
    }

    private ResultActions pendente(Usuario quem) throws Exception {
        return mockMvc.perform(get("/api/profissional/atendimentos/pendente")
            .header("Authorization", "Bearer " + jwtService.gerarToken(quem)));
    }

    private ResultActions acao(Usuario quem, Senha senha, String qual) throws Exception {
        return mockMvc.perform(post("/api/profissional/atendimentos/" + senha.getId() + "/" + qual)
            .header("Authorization", "Bearer " + jwtService.gerarToken(quem)));
    }

    private Senha noBanco(Senha senha) {
        return senhaRepository.findById(senha.getId()).get();
    }

    @Test
    void chamarGravaQuemChamou() throws Exception {
        Senha senha = presente(1);

        chamarProximo(profissional).andExpect(status().isOk());

        Senha chamada = noBanco(senha);
        assertEquals(StatusSenha.CHAMADA, chamada.getStatus());
        assertEquals(profissional.getId(), chamada.getChamadaPor().getId());
    }

    @Test
    void semNadaPendenteResponde204() throws Exception {
        pendente(profissional)
            .andExpect(status().isNoContent())
            .andExpect(content().string(""));
    }

    @Test
    void ctUs1403PacienteChamadoApareceEmOutroComputador() throws Exception {
        Senha senha = presente(1);
        chamarProximo(profissional).andExpect(status().isOk());

        pendente(profissional)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.senha.id").value(senha.getId()))
            .andExpect(jsonPath("$.senha.numero").value(1))
            .andExpect(jsonPath("$.senha.nomePaciente").value("Paciente 1"))
            .andExpect(jsonPath("$.senha.status").value("CHAMADA"))
            .andExpect(jsonPath("$.atendimento").isEmpty());
    }

    @Test
    void ctUs1403AtendimentoIniciadoApareceComOsHorarios() throws Exception {
        Senha senha = presente(1);
        chamarProximo(profissional).andExpect(status().isOk());
        acao(profissional, senha, "inicio").andExpect(status().isOk());

        pendente(profissional)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.senha.status").value("EM_ATENDIMENTO"))
            .andExpect(jsonPath("$.atendimento.status").value("EM_ATENDIMENTO"))
            .andExpect(jsonPath("$.atendimento.iniciadoEm").value("2026-12-08T12:00:00Z"));
    }

    @Test
    void ctUs1403DepoisDeFinalizarNadaFicaPendenteEOPacienteSaiDaFila() throws Exception {
        Senha senha = presente(1);
        chamarProximo(profissional).andExpect(status().isOk());
        acao(profissional, senha, "inicio").andExpect(status().isOk());
        acao(profissional, senha, "fim").andExpect(status().isOk());

        pendente(profissional).andExpect(status().isNoContent());
        assertEquals(StatusSenha.ATENDIDA, noBanco(senha).getStatus());
    }

    @Test
    void ctUs1404NaoChamaOProximoComPacienteChamadoPendente() throws Exception {
        Senha primeira = presente(1);
        Senha segunda = presente(2);
        chamarProximo(profissional).andExpect(status().isOk());

        chamarProximo(profissional)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.mensagem").value(MENSAGEM_PENDENTE));

        assertEquals(StatusSenha.CHAMADA, noBanco(primeira).getStatus());
        assertEquals(StatusSenha.PRESENTE, noBanco(segunda).getStatus());
    }

    @Test
    void ctUs1404NaoChamaOProximoComAtendimentoEmAndamento() throws Exception {
        Senha primeira = presente(1);
        Senha segunda = presente(2);
        chamarProximo(profissional).andExpect(status().isOk());
        acao(profissional, primeira, "inicio").andExpect(status().isOk());

        chamarProximo(profissional)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.mensagem").value(MENSAGEM_PENDENTE));

        assertEquals(StatusSenha.PRESENTE, noBanco(segunda).getStatus());
    }

    @Test
    void ctUs1404DepoisDeFinalizarChamaOProximo() throws Exception {
        Senha primeira = presente(1);
        Senha segunda = presente(2);
        chamarProximo(profissional).andExpect(status().isOk());
        acao(profissional, primeira, "inicio").andExpect(status().isOk());
        acao(profissional, primeira, "fim").andExpect(status().isOk());

        chamarProximo(profissional)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.senha.id").value(segunda.getId()));
    }

    @Test
    void pendenteDeUmProfissionalNaoTravaOColega() throws Exception {
        presente(1);
        Senha segunda = presente(2);
        chamarProximo(profissional).andExpect(status().isOk());

        pendente(colega).andExpect(status().isNoContent());
        chamarProximo(colega)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.senha.id").value(segunda.getId()));
    }

    @Test
    void quemIniciaOAtendimentoPassaASerOResponsavel() throws Exception {
        Senha senha = presente(1);
        chamarProximo(profissional).andExpect(status().isOk());

        // A colega do mesmo setor atende o paciente que o profissional chamou.
        acao(colega, senha, "inicio").andExpect(status().isOk());

        pendente(profissional).andExpect(status().isNoContent());
        pendente(colega)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.senha.id").value(senha.getId()))
            .andExpect(jsonPath("$.atendimento.status").value("EM_ATENDIMENTO"));
    }

    @Test
    void senhaPresaDeOntemNaoTravaOProfissional() throws Exception {
        Senha deOntem = senhaDoDia(1, HOJE.minusDays(1));
        deOntem.setStatus(StatusSenha.CHAMADA);
        deOntem.setChamadaEm(AGORA.minusSeconds(86_400));
        deOntem.setChamadaPor(profissional);
        senhaRepository.save(deOntem);
        Senha hoje = presente(1);

        pendente(profissional).andExpect(status().isNoContent());
        chamarProximo(profissional)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.senha.id").value(hoje.getId()));
    }

    @Test
    void outroPerfilNaoConsultaPendente() throws Exception {
        pendente(recepcionista).andExpect(status().isForbidden());
    }
}
