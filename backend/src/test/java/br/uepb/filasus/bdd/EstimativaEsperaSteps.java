package br.uepb.filasus.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.uepb.filasus.atendimento.Atendimento;
import br.uepb.filasus.atendimento.AtendimentoRepository;
import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.fila.ConfiguracaoServico;
import br.uepb.filasus.fila.ConfiguracaoServicoRepository;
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
 * Passos da US16 - Estimativa de espera (SCRUM-50), pela rota de posição da SCRUM-139 com a
 * estimativa da SCRUM-189 (média móvel da SCRUM-196). Dados fictícios.
 *
 * O histórico do dia é gravado direto no banco com horários de início e fim escolhidos, porque
 * o relógio dos cenários fica parado e atendimentos feitos pelas rotas durariam 0 minuto.
 */
public class EstimativaEsperaSteps {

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
    private AtendimentoRepository atendimentoRepository;

    private Usuario usuario;
    private Usuario profissional;
    private Servico servico;
    private final List<Paciente> pacientes = new ArrayList<>();
    private final List<Atendimento> atendimentos = new ArrayList<>();
    private MvcResult posicao;

    /** Apaga só o que o cenário criou. O atendimento sai antes da senha e a senha antes dos pacientes. */
    @After
    public void limparDados() {
        if (usuario == null) {
            return;
        }
        atendimentoRepository.deleteAll(atendimentos);
        senhaRepository.deleteAll();
        pacientes.forEach(pacienteRepository::delete);
        usuarioRepository.delete(usuario);
        usuarioRepository.delete(profissional);
        configuracaoServicoRepository.deleteAll();
        servicoRepository.deleteAll();
    }

    @Dado("que aguardo com a senha número {int} do serviço {string}")
    public void queAguardoComASenha(int numero, String nomeDoServico) {
        servico = servicoRepository.save(new Servico(nomeDoServico));
        configuracaoServicoRepository.save(new ConfiguracaoServico(servico,
            LocalTime.of(7, 0), LocalTime.of(17, 0), 40));
        profissional = usuarioRepository.save(new Usuario("Profissional Fictício", "profissional.us16.bdd@exemplo.test",
            protecaoCpf.hash("cpf-profissional-bdd-us16"), protecaoCpf.cifrar("11144477735"), "hash",
            Perfil.PROFISSIONAL));

        // Quem está na minha frente já fez o check-in e espera para ser chamado.
        for (int daFrente = 1; daFrente < numero; daFrente++) {
            criarSenha(pacienteSemLogin(daFrente), daFrente, StatusSenha.PRESENTE);
        }
        String chave = "cpf-paciente-bdd-us16";
        usuario = usuarioRepository.save(new Usuario("Paciente Fictício", "paciente.us16.bdd@exemplo.test",
            protecaoCpf.hash(chave), protecaoCpf.cifrar("52998224725"), "hash", Perfil.PACIENTE));
        Paciente eu = new Paciente("Paciente Fictício", protecaoCpf.hash(chave), protecaoCpf.cifrar("52998224725"),
            Prioridade.NENHUMA, Instant.now(clock));
        eu.setUsuario(usuario);
        pacientes.add(pacienteRepository.save(eu));
        criarSenha(eu, numero, StatusSenha.AGUARDANDO);
    }

    @E("há atendimentos finalizados hoje no serviço, de {int}, {int} e {int} minutos")
    public void haAtendimentosFinalizadosHoje(int primeiro, int segundo, int terceiro) {
        // Terminaram de manhã, em horários diferentes: o mais recente é o último da lista.
        Instant fim = Instant.now(clock).minus(Duration.ofHours(2));
        for (int minutos : new int[] {primeiro, segundo, terceiro}) {
            registrarAtendimentoFinalizado(fim, minutos);
            fim = fim.plus(Duration.ofMinutes(30));
        }
    }

    @E("ainda não houve atendimentos finalizados hoje no serviço")
    public void aindaNaoHouveAtendimentosHoje() {
        assertThat(atendimentos).isEmpty();
    }

    @Quando("vejo a minha posição na fila")
    public void vejoAMinhaPosicao() throws Exception {
        posicao = mockMvc.perform(get("/api/paciente/senhas")
                .header("Authorization", "Bearer " + jwtService.gerarToken(usuario)))
            .andReturn();
        assertThat(posicao.getResponse().getStatus()).isEqualTo(200);
    }

    @Entao("a estimativa de espera é de {int} minutos")
    public void aEstimativaEDe(int minutos) throws Exception {
        JsonNode estimativa = minhaSenha().get("estimativaMinutos");
        assertThat(estimativa).as("a resposta deve trazer a estimativa").isNotNull();
        assertThat(estimativa.isNull()).as("a estimativa não pode vir vazia").isFalse();
        assertThat(estimativa.asInt()).isEqualTo(minutos);
    }

    @E("a estimativa vem da média de {int} minutos por atendimento vezes {int} pessoas na minha frente")
    public void aEstimativaVemDaMedia(int mediaEmMinutos, int pessoasAFrente) throws Exception {
        assertThat(minhaSenha().get("pessoasAFrente").asInt()).isEqualTo(pessoasAFrente);
        assertThat(minhaSenha().get("estimativaMinutos").asInt()).isEqualTo(mediaEmMinutos * pessoasAFrente);
    }

    @Entao("não há estimativa de espera, para a tela mostrar que está indisponível")
    public void naoHaEstimativa() throws Exception {
        JsonNode estimativa = minhaSenha().get("estimativaMinutos");
        // O campo existe na resposta, mas vazio: a tela mostra "Estimativa indisponível no momento".
        assertThat(estimativa).as("o campo da estimativa deve existir na resposta").isNotNull();
        assertThat(estimativa.isNull()).isTrue();
    }

    @E("ainda vejo a minha posição {int} com {int} pessoas na minha frente")
    public void aindaVejoAMinhaPosicao(int posicaoNaFila, int pessoasAFrente) throws Exception {
        assertThat(minhaSenha().get("posicao").asInt()).isEqualTo(posicaoNaFila);
        assertThat(minhaSenha().get("pessoasAFrente").asInt()).isEqualTo(pessoasAFrente);
    }

    /** Atendimento de hoje, da senha de outro paciente, que terminou em fim e durou os minutos dados. */
    private void registrarAtendimentoFinalizado(Instant fim, int minutos) {
        int numero = 100 + atendimentos.size();
        Senha senha = criarSenha(pacienteSemLogin(numero), numero, StatusSenha.ATENDIDA);
        Atendimento atendimento = new Atendimento(senha, profissional, fim.minus(Duration.ofMinutes(minutos)));
        atendimento.setFinalizadoEm(fim);
        atendimentos.add(atendimentoRepository.save(atendimento));
    }

    private Paciente pacienteSemLogin(int numero) {
        String chave = "cpf-outro-bdd-us16-" + numero;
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

    /** A senha do paciente na resposta da consulta (é a única senha ativa dele). */
    private JsonNode minhaSenha() throws Exception {
        JsonNode lista = objectMapper.readTree(posicao.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(lista.size()).as("o paciente deve ter uma senha ativa").isEqualTo(1);
        return lista.get(0);
    }
}
