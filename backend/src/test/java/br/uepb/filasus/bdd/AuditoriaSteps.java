package br.uepb.filasus.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.paciente.ConsentimentoRepository;
import br.uepb.filasus.paciente.PacienteRepository;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Entao;
import io.cucumber.java.pt.Quando;

/** Passos da US20 - Auditoria de acessos (SCRUM-53). Dados fictícios. */
public class AuditoriaSteps {

    private static final String CPF_DO_PACIENTE = "86288366757";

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

    private final ObjectMapper json = new ObjectMapper();
    private final List<Integer> respostas = new ArrayList<>();

    private Usuario gestor;
    private Usuario recepcionista;
    private MvcResult consulta;
    private List<Map<String, Object>> logAntes;

    @Before("@us20")
    public void criarUsuarios() {
        // Limpeza direta no banco de teste: a aplicação não tem como apagar o log.
        jdbc.update("delete from auditoria_acesso");
        gestor = salvarUsuario("Gestora da Auditoria", "gestora", Perfil.GESTOR);
        recepcionista = salvarUsuario("Recepção da Auditoria", "recepcao", Perfil.RECEPCIONISTA);
    }

    @After("@us20")
    public void apagarDados() {
        pacienteRepository.findByCpfHash(protecaoCpf.hash(CPF_DO_PACIENTE)).ifPresent(paciente -> {
            consentimentoRepository.deleteAll(consentimentoRepository.findAll().stream()
                .filter(consentimento -> consentimento.getPaciente().getId().equals(paciente.getId()))
                .toList());
            pacienteRepository.delete(paciente);
        });
        jdbc.update("delete from auditoria_acesso");
        usuarioRepository.delete(gestor);
        usuarioRepository.delete(recepcionista);
    }

    private Usuario salvarUsuario(String nome, String apelido, Perfil perfil) {
        return usuarioRepository.save(new Usuario(nome, apelido + ".us20@exemplo.test",
            protecaoCpf.hash("cpf-us20-" + apelido), "cifrado", "hash", perfil));
    }

    private String token(Usuario usuario) {
        return "Bearer " + jwtService.gerarToken(usuario);
    }

    @Dado("que houve acessos a dados pessoais de um paciente")
    public void queHouveAcessos() throws Exception {
        MvcResult cadastro = mockMvc.perform(post("/api/recepcao/pacientes")
                .header("Authorization", token(recepcionista))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"Paciente da Auditoria\",\"cpf\":\"" + CPF_DO_PACIENTE + "\","
                    + "\"cartaoSus\":\"123456789012345\",\"consentimentoVerbal\":true}"))
            .andReturn();
        assertThat(cadastro.getResponse().getStatus()).isEqualTo(201);
    }

    @Quando("o gestor filtra o log por data e usuário")
    public void oGestorFiltraOLog() throws Exception {
        // O relógio dos cenários está parado em 10/11/2026 (CucumberSpringConfig).
        consulta = mockMvc.perform(get("/api/gestor/auditoria?de=2026-11-10&ate=2026-11-10&usuarioId="
                + recepcionista.getId())
                .header("Authorization", token(gestor)))
            .andReturn();
    }

    @Entao("ele vê o usuário, a data, a hora e a ação de cada registro")
    public void eleVeOsRegistros() throws Exception {
        assertThat(consulta.getResponse().getStatus()).isEqualTo(200);
        JsonNode registros = json.readTree(consulta.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(registros).isNotEmpty();
        for (JsonNode registro : registros) {
            assertThat(registro.get("usuario").asText()).isEqualTo("Recepção da Auditoria");
            assertThat(registro.get("ocorridoEm").asText()).isEqualTo("2026-11-10T12:00:00Z");
            assertThat(registro.get("acao").asText()).isEqualTo("CRIAR");
        }
    }

    @Quando("qualquer usuário tenta editar ou apagar um registro do log")
    public void tentaEditarOuApagar() throws Exception {
        logAntes = lerLog();
        Object id = logAntes.get(0).get("id");
        for (Usuario usuario : List.of(gestor, recepcionista)) {
            for (var pedido : List.of(put("/api/gestor/auditoria/" + id), patch("/api/gestor/auditoria/" + id),
                    delete("/api/gestor/auditoria/" + id), delete("/api/gestor/auditoria"))) {
                respostas.add(mockMvc.perform(pedido.header("Authorization", token(usuario)))
                    .andReturn().getResponse().getStatus());
            }
        }
    }

    @Entao("a ação não existe no sistema")
    public void aAcaoNaoExiste() {
        // 404 ou 405 para o gestor (não há rota); 403 para quem nem pode ver o log.
        assertThat(respostas).hasSize(8).allMatch(status -> status == 404 || status == 405 || status == 403);
        assertThat(respostas.subList(0, 4)).allMatch(status -> status == 404 || status == 405);
    }

    @E("o registro continua como estava")
    public void oRegistroContinua() {
        assertThat(lerLog()).isEqualTo(logAntes);
    }

    private List<Map<String, Object>> lerLog() {
        return jdbc.queryForList("select * from auditoria_acesso order by id");
    }
}
