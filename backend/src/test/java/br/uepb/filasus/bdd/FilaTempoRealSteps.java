package br.uepb.filasus.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.fila.ConfiguracaoServico;
import br.uepb.filasus.fila.ConfiguracaoServicoRepository;
import br.uepb.filasus.fila.FilaTempoRealService;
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

/**
 * Passos da US17 - Fila em tempo real (SCRUM-51), pelo canal SSE da SCRUM-192 e pela
 * consulta da SCRUM-139. Dados fictícios.
 */
public class FilaTempoRealSteps {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ProtecaoCpf protecaoCpf;

    @Autowired
    private Clock clock;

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
    private Usuario profissional;
    private final List<Paciente> pacientes = new ArrayList<>();
    private Servico servico;
    private MvcResult canal;
    /** O que o canal já tinha mandado quando caiu. */
    private String eventosAteCair;

    /** Apaga só o que o cenário criou. As senhas saem antes, porque apontam para os pacientes. */
    @After
    public void limparDados() {
        if (usuario == null) {
            return;
        }
        senhaRepository.deleteAll();
        pacientes.forEach(pacienteRepository::delete);
        usuarioRepository.delete(usuario);
        usuarioRepository.delete(profissional);
        configuracaoServicoRepository.deleteAll();
        servicoRepository.deleteAll();
    }

    @Dado("que estou com a tela da fila aberta com a senha número {int} do serviço {string}")
    public void queEstouComATelaAberta(int numero, String nomeDoServico) throws Exception {
        servico = servicoRepository.save(new Servico(nomeDoServico));
        configuracaoServicoRepository.save(new ConfiguracaoServico(servico,
            LocalTime.of(7, 0), LocalTime.of(17, 0), 40));
        Usuario novoProfissional = new Usuario("Profissional Fictício", "profissional.us17.bdd@exemplo.test",
            protecaoCpf.hash("cpf-profissional-bdd-us17"), protecaoCpf.cifrar("11144477735"), "hash",
            Perfil.PROFISSIONAL);
        novoProfissional.getSetores().add(servico);
        profissional = usuarioRepository.save(novoProfissional);

        // Quem está na minha frente já fez o check-in e pode ser chamado.
        for (int daFrente = 1; daFrente < numero; daFrente++) {
            criarSenha(pacienteSemLogin(daFrente), daFrente, StatusSenha.PRESENTE);
        }
        String chave = "cpf-paciente-bdd-us17";
        usuario = usuarioRepository.save(new Usuario("Paciente Fictício", "paciente.us17.bdd@exemplo.test",
            protecaoCpf.hash(chave), protecaoCpf.cifrar("52998224725"), "hash", Perfil.PACIENTE));
        Paciente eu = new Paciente("Paciente Fictício", protecaoCpf.hash(chave), protecaoCpf.cifrar("52998224725"),
            Prioridade.NENHUMA, Instant.now(clock));
        eu.setUsuario(usuario);
        Senha minha = criarSenha(pacienteRepository.save(eu), numero, StatusSenha.AGUARDANDO);
        pacientes.add(eu);

        canal = mockMvc.perform(get("/api/paciente/senhas/{id}/eventos", minha.getId())
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", "Bearer " + jwtService.gerarToken(usuario)))
            .andReturn();
        assertThat(canal.getRequest().isAsyncStarted()).isTrue();
    }

    @Dado("que a conexão em tempo real caiu")
    public void queAConexaoCaiu() throws Exception {
        // A conexão termina como quando a rede do paciente cai: o back-end deixa de acompanhar a senha.
        canal.getRequest().getAsyncContext().complete();
        eventosAteCair = eventos();
        assertThat(filaTempoRealService.conexoesAbertas(servico.getId())).isZero();
    }

    @Quando("o profissional chama outro paciente")
    public void oProfissionalChamaOutroPaciente() throws Exception {
        MvcResult chamada = mockMvc.perform(post("/api/profissional/chamadas")
                .header("Authorization", "Bearer " + jwtService.gerarToken(profissional)))
            .andReturn();
        assertThat(chamada.getResponse().getStatus()).isEqualTo(200);
    }

    @E("o canal em tempo real me mostra na posição {int} com {int} pessoa(s) na minha frente")
    public void oCanalMeMostraNaPosicao(int posicao, int pessoasAFrente) throws Exception {
        JsonNode ultima = ultimoEvento();
        assertThat(ultima.get("posicao").asInt()).isEqualTo(posicao);
        assertThat(ultima.get("pessoasAFrente").asInt()).isEqualTo(pessoasAFrente);
    }

    @Quando("passa o intervalo do heartbeat sem mudança na fila")
    public void passaOIntervaloDoHeartbeat() {
        // É o que o agendamento faz a cada 20 s (FilaTempoRealService.HEARTBEAT_MS).
        filaTempoRealService.enviarHeartbeat();
    }

    @Entao("o canal em tempo real recebe o heartbeat, que mostra que a conexão está viva")
    public void oCanalRecebeOHeartbeat() throws Exception {
        // A tela do paciente conta o heartbeat como sinal de vida; 30 s sem nada é canal mudo (SCRUM-200).
        assertThat(eventos()).contains(":ping");
        assertThat(filaTempoRealService.conexoesAbertas(servico.getId())).isEqualTo(1);
        assertThat(ultimoEvento().get("posicao").asInt()).isEqualTo(3);
    }

    @Entao("o canal caído não recebe a posição nova")
    public void oCanalCaidoNaoRecebe() throws Exception {
        assertThat(eventos()).isEqualTo(eventosAteCair);
    }

    @E("a consulta da minha fila mostra a posição {int} com {int} pessoa(s) na minha frente")
    public void aConsultaMostraAPosicao(int posicao, int pessoasAFrente) throws Exception {
        // É a consulta que a tela faz a cada 15 s enquanto o canal está fora (SCRUM-194).
        MvcResult consulta = mockMvc.perform(get("/api/paciente/senhas")
                .header("Authorization", "Bearer " + jwtService.gerarToken(usuario)))
            .andReturn();
        assertThat(consulta.getResponse().getStatus()).isEqualTo(200);
        JsonNode senha = objectMapper.readTree(consulta.getResponse().getContentAsString(StandardCharsets.UTF_8)).get(0);
        assertThat(senha.get("posicao").asInt()).isEqualTo(posicao);
        assertThat(senha.get("pessoasAFrente").asInt()).isEqualTo(pessoasAFrente);
    }

    private Paciente pacienteSemLogin(int numero) {
        String chave = "cpf-outro-bdd-us17-" + numero;
        Paciente outro = pacienteRepository.save(new Paciente("Outro Paciente " + numero, protecaoCpf.hash(chave),
            protecaoCpf.cifrar("61839205740"), Prioridade.NENHUMA, Instant.now(clock)));
        pacientes.add(outro);
        return outro;
    }

    private Senha criarSenha(Paciente dono, int numero, StatusSenha situacao) {
        Senha senha = new Senha(servico, dono, numero, LocalDate.now(clock), Prioridade.NENHUMA, Instant.now(clock));
        senha.setStatus(situacao);
        return senhaRepository.save(senha);
    }

    private String eventos() throws Exception {
        return canal.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** Dados do último evento "posicao" que chegou pelo canal. */
    private JsonNode ultimoEvento() throws Exception {
        String dados = null;
        for (String linha : eventos().split("\n")) {
            if (linha.startsWith("data:")) {
                dados = linha.substring("data:".length());
            }
        }
        assertThat(dados).as("o canal deve ter mandado ao menos uma posição").isNotNull();
        return objectMapper.readTree(dados);
    }
}
