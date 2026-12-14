package br.uepb.filasus.fila;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.paciente.Paciente;
import br.uepb.filasus.paciente.PacienteRepository;
import br.uepb.filasus.paciente.Prioridade;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/** Falta marcada pela recepção (US-12 - SCRUM-215). Dados fictícios. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FaltaSenhaControllerTest {

    /** 12:00 UTC = 09:00 no horário da UBS. */
    private static final Instant AGORA = Instant.parse("2026-12-15T12:00:00Z");
    private static final LocalDate HOJE = LocalDate.of(2026, 12, 15);

    /** Relógio parado no dia da fila. */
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

    private final List<Paciente> pacientes = new ArrayList<>();
    private Usuario recepcionista;
    private Usuario profissional;
    private Usuario usuarioPaciente;
    private Servico clinico;

    @BeforeEach
    void criarDados() {
        limparFila();
        clinico = servicoRepository.save(new Servico("Clínico"));

        recepcionista = usuarioRepository.save(new Usuario("Recepcionista Fictícia", "recepcao.falta@exemplo.test",
            protecaoCpf.hash("cpf-recepcao-falta"), protecaoCpf.cifrar("39053344705"), "hash",
            Perfil.RECEPCIONISTA));

        Usuario novoProfissional = new Usuario("Profissional Fictício", "profissional.falta@exemplo.test",
            protecaoCpf.hash("cpf-profissional-falta"), protecaoCpf.cifrar("11144477735"), "hash",
            Perfil.PROFISSIONAL);
        novoProfissional.getSetores().add(clinico);
        profissional = usuarioRepository.save(novoProfissional);

        usuarioPaciente = usuarioRepository.save(new Usuario("Paciente Fictício", "paciente.falta@exemplo.test",
            protecaoCpf.hash("cpf-paciente-falta"), protecaoCpf.cifrar("52998224725"), "hash", Perfil.PACIENTE));
    }

    /** Apaga só o que o teste criou. Os usuários saem antes dos serviços por causa do setor. */
    @AfterEach
    void limparDados() {
        senhaRepository.deleteAll();
        usuarioRepository.delete(recepcionista);
        usuarioRepository.delete(profissional);
        usuarioRepository.delete(usuarioPaciente);
        for (Paciente paciente : pacientes) {
            pacienteRepository.delete(paciente);
        }
        pacientes.clear();
        servicoRepository.deleteAll();
    }

    private void limparFila() {
        senhaRepository.deleteAll();
        servicoRepository.deleteAll();
    }

    private Senha criarSenha(int numero, StatusSenha situacao, int chamadas) {
        String chave = "paciente-falta-" + pacientes.size();
        Paciente paciente = pacienteRepository.save(new Paciente("Paciente " + numero, protecaoCpf.hash(chave),
            protecaoCpf.cifrar("52998224725"), Prioridade.NENHUMA, AGORA));
        pacientes.add(paciente);

        Senha senha = new Senha(clinico, paciente, numero, HOJE, Prioridade.NENHUMA, AGORA);
        senha.setStatus(situacao);
        if (chamadas > 0) {
            senha.setChamadaEm(AGORA);
            senha.setChamadaPor(profissional);
            senha.setQuantidadeChamadas(chamadas);
        }
        return senhaRepository.save(senha);
    }

    private ResultActions marcarFalta(Usuario quem, Long senhaId) throws Exception {
        return mockMvc.perform(put("/api/recepcao/senhas/" + senhaId + "/falta")
            .header("Authorization", "Bearer " + jwtService.gerarToken(quem)));
    }

    private Senha noBanco(Senha senha) {
        return senhaRepository.findById(senha.getId()).get();
    }

    @Test
    void senhaChamadaTresVezesFicaFaltosa() throws Exception {
        Senha senha = criarSenha(7, StatusSenha.CHAMADA, 3);

        marcarFalta(recepcionista, senha.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.numero").value(7))
            .andExpect(jsonPath("$.servico").value("Clínico"))
            .andExpect(jsonPath("$.status").value("FALTOSO"))
            .andExpect(jsonPath("$.quantidadeChamadas").value(3));

        assertEquals(StatusSenha.FALTOSO, noBanco(senha).getStatus());
    }

    @Test
    void senhaFaltosaSaiDaFilaEOProfissionalChamaOProximo() throws Exception {
        Senha faltosa = criarSenha(1, StatusSenha.CHAMADA, 3);
        criarSenha(2, StatusSenha.PRESENTE, 0);

        marcarFalta(recepcionista, faltosa.getId()).andExpect(status().isOk());

        assertEquals(List.of(), senhaRepository.buscarSenhasAtivas(faltosa.getPaciente(), HOJE));
        mockMvc.perform(post("/api/profissional/chamadas")
                .header("Authorization", "Bearer " + jwtService.gerarToken(profissional)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.senha.numero").value(2));
    }

    @Test
    void senhaChamadaMenosDeTresVezesResponde409() throws Exception {
        Senha senha = criarSenha(4, StatusSenha.CHAMADA, 2);

        marcarFalta(recepcionista, senha.getId())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.mensagem")
                .value("A senha 004 foi chamada 2 vezes. A falta só pode ser marcada depois de 3 chamadas"));

        assertEquals(StatusSenha.CHAMADA, noBanco(senha).getStatus());
    }

    @Test
    void senhaChamadaUmaVezUsaOSingular() throws Exception {
        Senha senha = criarSenha(5, StatusSenha.CHAMADA, 1);

        marcarFalta(recepcionista, senha.getId())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.mensagem")
                .value("A senha 005 foi chamada 1 vez. A falta só pode ser marcada depois de 3 chamadas"));
    }

    @Test
    void senhaQueNaoEstaChamadaResponde409() throws Exception {
        Senha presente = criarSenha(1, StatusSenha.PRESENTE, 0);
        Senha emAtendimento = criarSenha(2, StatusSenha.EM_ATENDIMENTO, 3);
        Senha jaFaltosa = criarSenha(3, StatusSenha.FALTOSO, 3);

        for (Senha senha : List.of(presente, emAtendimento, jaFaltosa)) {
            marcarFalta(recepcionista, senha.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem")
                    .value("Só é possível marcar falta em uma senha chamada que ainda não foi atendida"));
        }

        assertEquals(StatusSenha.PRESENTE, noBanco(presente).getStatus());
        assertEquals(StatusSenha.EM_ATENDIMENTO, noBanco(emAtendimento).getStatus());
    }

    @Test
    void senhaQueNaoExisteResponde404() throws Exception {
        marcarFalta(recepcionista, 999_999L)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.mensagem").value("Senha não encontrada"));
    }

    @Test
    void profissionalEPacienteNaoMarcamFalta() throws Exception {
        Senha senha = criarSenha(1, StatusSenha.CHAMADA, 3);

        marcarFalta(profissional, senha.getId()).andExpect(status().isForbidden());
        marcarFalta(usuarioPaciente, senha.getId()).andExpect(status().isForbidden());

        assertEquals(StatusSenha.CHAMADA, noBanco(senha).getStatus());
    }

    @Test
    void semLoginResponde401() throws Exception {
        Senha senha = criarSenha(1, StatusSenha.CHAMADA, 3);

        mockMvc.perform(put("/api/recepcao/senhas/" + senha.getId() + "/falta"))
            .andExpect(status().isUnauthorized());
    }
}
