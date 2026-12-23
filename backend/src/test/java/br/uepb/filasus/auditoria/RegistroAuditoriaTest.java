package br.uepb.filasus.auditoria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.fila.Senha;
import br.uepb.filasus.fila.SenhaRepository;
import br.uepb.filasus.fila.Servico;
import br.uepb.filasus.fila.ServicoRepository;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.paciente.ConsentimentoRepository;
import br.uepb.filasus.paciente.PacienteRepository;
import br.uepb.filasus.paciente.Prioridade;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/** Registro dos acessos a dados de paciente (US20 - SCRUM-211). Dados fictícios. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RegistroAuditoriaTest {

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
    private ConsentimentoRepository consentimentoRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SenhaRepository senhaRepository;

    @Autowired
    private ServicoRepository servicoRepository;

    private Usuario recepcionista;

    @BeforeEach
    void criarDados() {
        limparPacientes();
        recepcionista = usuarioRepository.save(new Usuario("Recepcionista Fictícia", "recepcao.auditoria@exemplo.test",
            protecaoCpf.hash("cpf-recepcao-auditoria"), protecaoCpf.cifrar("39053344705"), "hash",
            Perfil.RECEPCIONISTA));
    }

    @AfterEach
    void limparDados() {
        limparPacientes();
        usuarioRepository.delete(recepcionista);
    }

    /** Os pacientes criados aqui têm consentimento e, no autocadastro, um login. */
    private void limparPacientes() {
        consentimentoRepository.deleteAll();
        pacienteRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(usuario -> "autocadastro.auditoria@exemplo.test".equals(usuario.getEmail()))
            .forEach(usuarioRepository::delete);
    }

    private String token(Usuario usuario) {
        return "Bearer " + jwtService.gerarToken(usuario);
    }

    private void cadastrarPelaRecepcao(String nome) throws Exception {
        mockMvc.perform(post("/api/recepcao/pacientes")
                .header("Authorization", token(recepcionista))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"" + nome + "\",\"cpf\":\"52998224725\",\"cartaoSus\":\"123456789012345\","
                    + "\"consentimentoVerbal\":true}"))
            .andExpect(status().isCreated());
    }

    private List<Map<String, Object>> registrosDoPaciente(Long pacienteId) {
        return jdbc.queryForList("select usuario_id, acao, entidade, entidade_id, ocorrido_em "
            + "from auditoria_acesso where paciente_id = ? order by id", pacienteId);
    }

    private Long unicoPaciente() {
        return pacienteRepository.findAll().get(0).getId();
    }

    @Test
    void cadastroPelaRecepcaoGravaQuemCriouQuandoEQualPaciente() throws Exception {
        cadastrarPelaRecepcao("Paciente Auditado");

        Long pacienteId = unicoPaciente();
        // unicoPaciente() lê pelo repositório, fora de um pedido: não gera registro.
        List<Map<String, Object>> registros = registrosDoPaciente(pacienteId);
        assertEquals(1, registros.size());
        assertEquals(recepcionista.getId(), ((Number) registros.get(0).get("usuario_id")).longValue());
        assertEquals("CRIAR", registros.get(0).get("acao"));
        assertEquals("paciente", registros.get(0).get("entidade"));
        assertEquals(pacienteId, ((Number) registros.get(0).get("entidade_id")).longValue());
        assertNotNull(registros.get(0).get("ocorrido_em"));
    }

    @Test
    void autocadastroGravaOProprioPacienteComoUsuario() throws Exception {
        mockMvc.perform(post("/pacientes/autocadastro")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"Paciente Sozinho\",\"cpf\":\"11144477735\",\"cartaoSus\":\"123456789012345\","
                    + "\"email\":\"autocadastro.auditoria@exemplo.test\",\"senha\":\"senha-de-teste\","
                    + "\"aceiteTermo\":true}"))
            .andExpect(status().isCreated());

        Long pacienteId = unicoPaciente();
        Long loginId = usuarioRepository.findAll().stream()
            .filter(usuario -> "autocadastro.auditoria@exemplo.test".equals(usuario.getEmail()))
            .findFirst().orElseThrow().getId();

        List<Map<String, Object>> registros = registrosDoPaciente(pacienteId);
        assertEquals(1, registros.size());
        assertEquals(loginId, ((Number) registros.get(0).get("usuario_id")).longValue());
        assertEquals("CRIAR", registros.get(0).get("acao"));
    }

    @Test
    void consultaDaEquipeGravaConsultar() throws Exception {
        cadastrarPelaRecepcao("Paciente Consultado");
        Long pacienteId = unicoPaciente();

        // A busca do check-in é POST, mas só lê os dados.
        mockMvc.perform(post("/api/recepcao/check-in/busca")
                .header("Authorization", token(recepcionista))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"busca\":\"52998224725\"}"));

        List<Map<String, Object>> registros = registrosDoPaciente(pacienteId);
        assertEquals("CRIAR", registros.get(0).get("acao"));
        assertTrue(registros.size() > 1);
        registros.stream().skip(1).forEach(registro -> assertEquals("CONSULTAR", registro.get("acao")));
    }

    @Test
    void prioridadeNaSenhaGravaAlteracaoDoDono() throws Exception {
        cadastrarPelaRecepcao("Paciente Prioritário");
        Long pacienteId = unicoPaciente();
        Servico servico = servicoRepository.save(new Servico("Serviço da Auditoria"));
        Senha senha = senhaRepository.save(new Senha(servico, pacienteRepository.findById(pacienteId).orElseThrow(),
            1, LocalDate.of(2026, 11, 10), Prioridade.NENHUMA, Instant.now()));
        try {
            mockMvc.perform(put("/api/recepcao/senhas/" + senha.getId() + "/prioridade")
                    .header("Authorization", token(recepcionista))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"prioridade\":\"IDOSO\"}"))
                .andExpect(status().isOk());

            List<Map<String, Object>> registros = registrosDoPaciente(pacienteId);
            assertEquals(2, registros.size());
            assertEquals("ALTERAR", registros.get(1).get("acao"));
        } finally {
            senhaRepository.deleteById(senha.getId());
            servicoRepository.delete(servico);
        }
    }

    @Test
    void pedidoRecusadoNaoGravaNada() throws Exception {
        cadastrarPelaRecepcao("Paciente Protegido");
        Long pacienteId = unicoPaciente();

        mockMvc.perform(get("/api/profissional/atendimentos/pendente").header("Authorization", token(recepcionista)))
            .andExpect(status().isForbidden());

        assertEquals(1, registrosDoPaciente(pacienteId).size());
    }
}
