package br.uepb.filasus.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.uepb.filasus.atendimento.Atendimento;
import br.uepb.filasus.atendimento.AtendimentoRepository;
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
import io.cucumber.java.After;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Entao;
import io.cucumber.java.pt.Quando;

/** Passos da US25 - Gestor remove funcionário (SCRUM-18), pelo endpoint da SCRUM-218. Dados fictícios. */
public class RemoverFuncionarioSteps {

    private static final String ROTA = "/api/gestor/funcionarios";
    private static final String SENHA_DO_PROFISSIONAL = "inicial123";
    private static final String EMAIL_PROFISSIONAL = "profissional.us25.bdd@exemplo.test";
    private static final String SETOR = "Setor US25 BDD";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ProtecaoCpf protecaoCpf;

    @Autowired
    private Clock clock;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private ServicoRepository servicoRepository;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private SenhaRepository senhaRepository;

    @Autowired
    private AtendimentoRepository atendimentoRepository;

    private Usuario gestor;
    private Usuario profissional;
    private Servico setor;
    private Paciente paciente;
    private Atendimento atendimento;
    private MvcResult resposta;

    /**
     * Apaga só o que o cenário criou: atendimento e senha antes do paciente e do profissional,
     * e o setor depois do profissional ligado a ele. Roda antes dos @After sem tag das outras
     * histórias (order maior roda primeiro), que apagam todos os serviços.
     */
    @After(value = "@us25", order = 20000)
    public void limparDados() {
        if (atendimento != null) {
            atendimentoRepository.delete(atendimento);
            senhaRepository.delete(atendimento.getSenha());
        }
        if (paciente != null) {
            pacienteRepository.delete(paciente);
        }
        if (profissional != null) {
            usuarioRepository.delete(profissional);
        }
        if (gestor != null) {
            usuarioRepository.delete(gestor);
        }
        if (setor != null) {
            servicoRepository.delete(setor);
        }
    }

    @Dado("que sou o gestor da UBS e o profissional {string} está ativo, com um atendimento no histórico")
    public void queOProfissionalEstaAtivo(String nome) {
        criarGestor();
        setor = servicoRepository.save(new Servico(SETOR));
        Usuario novo = new Usuario(nome, EMAIL_PROFISSIONAL, protecaoCpf.hash("15350946056"),
            protecaoCpf.cifrar("15350946056"), passwordEncoder.encode(SENHA_DO_PROFISSIONAL), Perfil.PROFISSIONAL);
        novo.getSetores().add(setor);
        profissional = usuarioRepository.save(novo);

        // Um atendimento já finalizado por ele, que precisa continuar no histórico.
        paciente = pacienteRepository.save(new Paciente("Paciente Fictício", protecaoCpf.hash("27493186050"),
            protecaoCpf.cifrar("27493186050"), Prioridade.NENHUMA, Instant.now(clock)));
        Senha senha = new Senha(setor, paciente, 1, LocalDate.now(clock), Prioridade.NENHUMA, Instant.now(clock));
        senha.setStatus(StatusSenha.ATENDIDA);
        atendimento = atendimentoRepository.save(
            new Atendimento(senhaRepository.save(senha), profissional, Instant.now(clock)));
    }

    @Dado("que sou o gestor da UBS com o acesso ativo")
    public void queSouOGestorComAcessoAtivo() {
        criarGestor();
    }

    @Quando("removo o profissional {string} e confirmo")
    public void removoOProfissional(String nome) throws Exception {
        assertThat(profissional.getNome()).isEqualTo(nome);
        // A confirmação é da tela (SCRUM-219); confirmada, ela chama esta rota.
        resposta = remover(profissional.getId());
        assertThat(resposta.getResponse().getStatus()).isEqualTo(204);
    }

    @Quando("tento remover o meu próprio usuário")
    public void tentoRemoverOMeuProprioUsuario() throws Exception {
        resposta = remover(gestor.getId());
    }

    @Entao("ele perde o acesso ao sistema")
    public void elePerdeOAcesso() throws Exception {
        MvcResult login = mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"" + EMAIL_PROFISSIONAL + "\",\"senha\":\"" + SENHA_DO_PROFISSIONAL + "\"}"))
            .andReturn();
        assertThat(login.getResponse().getStatus()).isEqualTo(401);

        // O token que ele já tinha também deixa de valer.
        MvcResult comTokenAntigo = mockMvc.perform(get("/api/profissional/atendimentos/pendente")
                .header("Authorization", "Bearer " + jwtService.gerarToken(profissional)))
            .andReturn();
        assertThat(comTokenAntigo.getResponse().getStatus()).isEqualTo(401);
    }

    @E("ele sai da lista de usuários ativos")
    public void eleSaiDaListaDeAtivos() throws Exception {
        MvcResult lista = mockMvc.perform(get(ROTA).header("Authorization", tokenDoGestor())).andReturn();
        assertThat(lista.getResponse().getStatus()).isEqualTo(200);
        JsonNode usuarios = objectMapper.readTree(lista.getResponse().getContentAsString(StandardCharsets.UTF_8));
        for (JsonNode usuario : usuarios) {
            assertThat(usuario.get("email").asText()).isNotEqualTo(EMAIL_PROFISSIONAL);
        }
        // O registro continua no banco, só inativo.
        assertThat(usuarioRepository.findById(profissional.getId()).orElseThrow().isAtivo()).isFalse();
    }

    @E("o histórico de atendimentos dele é mantido")
    public void oHistoricoEMantido() {
        Atendimento salvo = atendimentoRepository.findById(atendimento.getId()).orElseThrow();
        assertThat(salvo.getProfissional().getId()).isEqualTo(profissional.getId());
    }

    @Entao("o gestor vê o aviso {string}")
    public void oGestorVeOAviso(String mensagem) throws Exception {
        assertThat(resposta.getResponse().getStatus()).isEqualTo(409);
        JsonNode corpo = objectMapper.readTree(resposta.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(corpo.get("mensagem").asText()).isEqualTo(mensagem);
    }

    @E("nada é alterado no meu acesso")
    public void nadaEAlterado() throws Exception {
        assertThat(usuarioRepository.findById(gestor.getId()).orElseThrow().isAtivo()).isTrue();
        MvcResult lista = mockMvc.perform(get(ROTA).header("Authorization", tokenDoGestor())).andReturn();
        assertThat(lista.getResponse().getStatus()).isEqualTo(200);
    }

    /** Salvo no banco para o token sair com o id real do gestor no "sub". */
    private void criarGestor() {
        gestor = usuarioRepository.save(new Usuario("Gestora Fictícia", "gestora.us25.bdd@exemplo.test",
            protecaoCpf.hash("11144477735"), protecaoCpf.cifrar("11144477735"), "hash", Perfil.GESTOR));
    }

    private MvcResult remover(Long id) throws Exception {
        return mockMvc.perform(delete(ROTA + "/" + id).header("Authorization", tokenDoGestor())).andReturn();
    }

    private String tokenDoGestor() {
        return "Bearer " + jwtService.gerarToken(gestor);
    }
}
