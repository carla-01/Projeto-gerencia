package br.uepb.filasus.bdd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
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

/**
 * Passos da US14 - Iniciar e finalizar atendimento (SCRUM-48), pelos endpoints da SCRUM-167,
 * e da US15 - Registrar observação curta (SCRUM-49), pelo endpoint da SCRUM-186 (SCRUM-188).
 * CT-US14-03 e CT-US14-04 cobrem o bug SCRUM-178 (senha presa em CHAMADA ou EM_ATENDIMENTO).
 * O passo do horário do serviço é o de EntradaFilaSteps. Dados fictícios.
 */
public class AtendimentoSteps {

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
    private SenhaRepository senhaRepository;

    @Autowired
    private AtendimentoRepository atendimentoRepository;

    private Usuario profissional;
    private Servico setor;
    /** Senha, paciente e login de cada número de senha. */
    private final Map<Integer, Senha> senhas = new HashMap<>();
    private final Map<Integer, Paciente> pacientes = new HashMap<>();
    private final Map<Integer, Usuario> logins = new HashMap<>();
    private Long senhaChamadaId;
    private MvcResult resposta;
    /** Observação enviada ao finalizar (US15). */
    private String observacao;
    /** Recepcionista e gestor da US15, para conferir que não veem a observação. */
    private final List<Usuario> outrosPerfis = new ArrayList<>();

    /**
     * Apaga só o que o cenário criou. Roda antes das outras limpezas (order maior): o atendimento
     * aponta para a senha, que EntradaFilaSteps apaga, e o setor aponta para o serviço.
     */
    @After(order = 30000)
    public void limparDados() {
        if (profissional == null) {
            return;
        }
        atendimentoRepository.deleteAll();
        senhaRepository.deleteAll();
        usuarioRepository.delete(profissional);
        for (Paciente paciente : pacientes.values()) {
            pacienteRepository.delete(paciente);
        }
        for (Usuario login : logins.values()) {
            usuarioRepository.delete(login);
        }
        for (Usuario outro : outrosPerfis) {
            usuarioRepository.delete(outro);
        }
    }

    @Dado("que atendo no setor {string}")
    public void queAtendoNoSetor(String nomeDoServico) {
        setor = servicoRepository.findByNome(nomeDoServico).orElseThrow();
        Usuario novo = new Usuario("Profissional Fictício", "atendimento.bdd@exemplo.test",
            protecaoCpf.hash("cpf-profissional-bdd-us14"), protecaoCpf.cifrar("11144477735"), "hash",
            Perfil.PROFISSIONAL);
        novo.getSetores().add(setor);
        profissional = usuarioRepository.save(novo);
    }

    /** O paciente faz check-in e o profissional chama pelo "Chamar próximo" (US13). */
    @Dado("que chamei o paciente da senha número {int}")
    public void queChameiOPaciente(int numero) throws Exception {
        criarSenhaPresente(numero);
        MvcResult chamada = mockMvc.perform(post("/api/profissional/chamadas")
                .header("Authorization", "Bearer " + token()))
            .andReturn();
        assertEquals(200, chamada.getResponse().getStatus());
        JsonNode senha = corpo(chamada).get("senha");
        assertEquals(numero, senha.get("numero").asInt());
        senhaChamadaId = senha.get("id").asLong();
    }

    @E("que o atendimento não foi iniciado")
    public void queOAtendimentoNaoFoiIniciado() {
        assertTrue(atendimentoRepository.findBySenha_Id(senhaChamadaId).isEmpty());
    }

    @Quando("clico em iniciar e depois em finalizar")
    public void clicoEmIniciarEDepoisEmFinalizar() throws Exception {
        MvcResult inicio = enviar("inicio");
        assertEquals(200, inicio.getResponse().getStatus());
        assertEquals("EM_ATENDIMENTO", corpo(inicio).get("status").asText());
        resposta = enviar("fim");
        assertEquals(200, resposta.getResponse().getStatus());
    }

    @Quando("tento finalizar")
    public void tentoFinalizar() throws Exception {
        resposta = enviar("fim");
    }

    @Entao("os horários de início e fim ficam gravados")
    public void osHorariosFicamGravados() throws Exception {
        Atendimento atendimento = atendimentoRepository.findBySenha_Id(senhaChamadaId).orElseThrow();
        assertEquals(Instant.now(clock), atendimento.getIniciadoEm());
        assertEquals(Instant.now(clock), atendimento.getFinalizadoEm());
        assertEquals(profissional.getId(), atendimento.getProfissional().getId());

        JsonNode corpo = corpo(resposta);
        assertNotNull(corpo.get("iniciadoEm").textValue());
        assertNotNull(corpo.get("finalizadoEm").textValue());
    }

    @Entao("o sistema pede {string}")
    public void oSistemaPede(String mensagem) throws Exception {
        assertEquals(409, resposta.getResponse().getStatus());
        assertEquals(mensagem, corpo(resposta).get("mensagem").asText());
    }

    @E("a senha número {int} fica com a situação {string}")
    public void aSenhaFicaComASituacao(int numero, String situacao) {
        Senha senha = senhaRepository.findById(senhas.get(numero).getId()).orElseThrow();
        assertEquals(StatusSenha.valueOf(situacao), senha.getStatus());
    }

    /** Na área do paciente (GET /api/paciente/senhas) só aparecem as senhas que ainda valem. */
    @E("o paciente da senha número {int} sai da fila")
    public void oPacienteSaiDaFila(int numero) throws Exception {
        MvcResult minhaFila = mockMvc.perform(get("/api/paciente/senhas")
                .header("Authorization", "Bearer " + jwtService.gerarToken(logins.get(numero))))
            .andReturn();
        assertEquals(200, minhaFila.getResponse().getStatus());
        assertEquals(0, corpo(minhaFila).size());
    }

    // ------------------------------------------------------------------
    // SCRUM-178 - Senha presa em CHAMADA ou EM_ATENDIMENTO (CT-US14-03 e CT-US14-04)
    // ------------------------------------------------------------------

    @Dado("que chamei um paciente e não finalizei o atendimento")
    public void queChameiUmPacienteENaoFinalizei() throws Exception {
        queChameiOPaciente(1);
    }

    /**
     * Outro computador: um login novo, sem nada guardado da tela anterior. A tela só sabe quem
     * está pendente pelo GET /pendente.
     */
    @Quando("abro a tela do profissional em outro computador")
    public void abroATelaEmOutroComputador() throws Exception {
        senhaChamadaId = null;
        resposta = mockMvc.perform(get("/api/profissional/atendimentos/pendente")
                .header("Authorization", "Bearer " + token()))
            .andReturn();
    }

    @Entao("vejo o paciente anterior e posso iniciar ou encerrar o atendimento dele")
    public void vejoOPacienteAnteriorEPossoAtender() throws Exception {
        assertEquals(200, resposta.getResponse().getStatus());
        JsonNode senha = corpo(resposta).get("senha");
        assertEquals(senhas.get(1).getId(), senha.get("id").asLong());
        assertEquals("CHAMADA", senha.get("status").asText());
        assertTrue(corpo(resposta).get("atendimento").isNull());

        // Com o id que veio do servidor, inicia e encerra o atendimento neste computador.
        senhaChamadaId = senha.get("id").asLong();
        clicoEmIniciarEDepoisEmFinalizar();
    }

    /** Paciente 1 chamado e sem atendimento iniciado; o paciente 2 já fez check-in e espera. */
    @Dado("que chamei um paciente e não iniciei o atendimento")
    public void queChameiUmPacienteENaoIniciei() throws Exception {
        queChameiOPaciente(1);
        queOAtendimentoNaoFoiIniciado();
        criarSenhaPresente(2);
    }

    @Quando("tento chamar o próximo")
    public void tentoChamarOProximo() throws Exception {
        resposta = mockMvc.perform(post("/api/profissional/chamadas")
                .header("Authorization", "Bearer " + token()))
            .andReturn();
    }

    @Entao("o sistema pede para iniciar ou encerrar o atendimento pendente antes")
    public void oSistemaPedeParaResolverOPendente() throws Exception {
        assertEquals(409, resposta.getResponse().getStatus());
        assertEquals("Você ainda não finalizou o atendimento da senha 001. "
            + "Inicie ou finalize esse atendimento antes de chamar o próximo",
            corpo(resposta).get("mensagem").asText());
    }

    // ------------------------------------------------------------------
    // US15 - Registrar observação curta (SCRUM-188)
    // ------------------------------------------------------------------

    /** Paciente chamado e atendimento iniciado: o próximo passo é finalizar. */
    @Dado("que estou finalizando o atendimento da senha número {int}")
    public void queEstouFinalizandoOAtendimento(int numero) throws Exception {
        queChameiOPaciente(numero);
        MvcResult inicio = enviar("inicio");
        assertEquals(200, inicio.getResponse().getStatus());
    }

    @Dado("que estou escrevendo a observação do atendimento da senha número {int}")
    public void queEstouEscrevendoAObservacao(int numero) throws Exception {
        queEstouFinalizandoOAtendimento(numero);
    }

    @Quando("escrevo {int} caracteres e salvo")
    public void escrevoCaracteresESalvo(int quantidade) throws Exception {
        observacao = textoCom(quantidade);
        resposta = finalizarComObservacao(observacao);
    }

    @Quando("passo de {int} caracteres e tento salvar")
    public void passoDeCaracteresETentoSalvar(int limite) throws Exception {
        observacao = textoCom(limite + 1);
        resposta = finalizarComObservacao(observacao);
    }

    /**
     * O histórico do paciente é o atendimento da senha dele: a observação fica gravada e o
     * profissional a vê ao consultar a senha (GET /api/profissional/atendimentos/{senhaId}).
     */
    @Entao("a observação fica no histórico do paciente")
    public void aObservacaoFicaNoHistorico() throws Exception {
        assertEquals(200, resposta.getResponse().getStatus());
        assertEquals(observacao, corpo(resposta).get("observacao").asText());
        assertEquals("ATENDIDA", corpo(resposta).get("status").asText());

        Atendimento atendimento = atendimentoRepository.findBySenha_Id(senhaChamadaId).orElseThrow();
        assertEquals(observacao, atendimento.getObservacao());

        MvcResult consulta = consultarComo(profissional);
        assertEquals(200, consulta.getResponse().getStatus());
        assertEquals(observacao, corpo(consulta).get("atendimento").get("observacao").asText());
    }

    /** Recepcionista, gestor e o próprio paciente recebem 403 e a área do paciente não mostra o texto. */
    @E("a observação é visível só para profissionais")
    public void aObservacaoEVisivelSoParaProfissionais() throws Exception {
        outrosPerfis.add(usuarioRepository.save(new Usuario("Recepcionista Fictícia",
            "recepcao.observacao.bdd@exemplo.test", protecaoCpf.hash("cpf-recepcao-bdd-us15"),
            protecaoCpf.cifrar("39053344705"), "hash", Perfil.RECEPCIONISTA)));
        outrosPerfis.add(usuarioRepository.save(new Usuario("Gestora Fictícia",
            "gestor.observacao.bdd@exemplo.test", protecaoCpf.hash("cpf-gestor-bdd-us15"),
            protecaoCpf.cifrar("16899535009"), "hash", Perfil.GESTOR)));

        Usuario paciente = logins.get(senhas.values().iterator().next().getNumero());
        for (Usuario outro : List.of(outrosPerfis.get(0), outrosPerfis.get(1), paciente)) {
            assertEquals(403, consultarComo(outro).getResponse().getStatus(), "perfil " + outro.getPerfil());
        }

        MvcResult areaDoPaciente = mockMvc.perform(get("/api/paciente/senhas")
                .header("Authorization", "Bearer " + jwtService.gerarToken(paciente)))
            .andReturn();
        assertEquals(200, areaDoPaciente.getResponse().getStatus());
        assertFalse(areaDoPaciente.getResponse().getContentAsString(StandardCharsets.UTF_8).contains(observacao));
    }

    @Entao("o sistema impede e mostra o limite {string}")
    public void oSistemaImpedeEMostraOLimite(String mensagem) throws Exception {
        assertEquals(400, resposta.getResponse().getStatus());
        assertEquals("observacao", corpo(resposta).get("campo").asText());
        assertEquals(mensagem, corpo(resposta).get("mensagem").asText());

        // Nada foi gravado: o atendimento continua aberto, sem observação.
        Atendimento atendimento = atendimentoRepository.findBySenha_Id(senhaChamadaId).orElseThrow();
        assertNull(atendimento.getObservacao());
        assertNull(atendimento.getFinalizadoEm());
    }

    /**
     * Texto fictício com a quantidade exata de caracteres. Termina em ponto, e não em espaço,
     * porque o back-end tira os espaços das pontas antes de gravar.
     */
    private static String textoCom(int quantidade) {
        return "Retorno em 30 dias. ".repeat(quantidade / 20 + 1).substring(0, quantidade - 1) + ".";
    }

    private MvcResult finalizarComObservacao(String texto) throws Exception {
        String corpo = objectMapper.writeValueAsString(Map.of("observacao", texto));
        return mockMvc.perform(post("/api/profissional/atendimentos/" + senhaChamadaId + "/fim")
                .header("Authorization", "Bearer " + token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpo))
            .andReturn();
    }

    private MvcResult consultarComo(Usuario quem) throws Exception {
        return mockMvc.perform(get("/api/profissional/atendimentos/" + senhaChamadaId)
                .header("Authorization", "Bearer " + jwtService.gerarToken(quem)))
            .andReturn();
    }

    /** Paciente com login e uma senha de hoje, com check-in feito, no setor do profissional. */
    private void criarSenhaPresente(int numero) {
        String chave = "cpf-paciente-bdd-us14-" + numero;
        Usuario login = usuarioRepository.save(new Usuario("Paciente Fictício " + numero,
            "paciente" + numero + ".atendimento.bdd@exemplo.test", protecaoCpf.hash(chave),
            protecaoCpf.cifrar("52998224725"), "hash", Perfil.PACIENTE));
        Paciente novo = new Paciente("Paciente Fictício " + numero, protecaoCpf.hash(chave),
            protecaoCpf.cifrar("52998224725"), Prioridade.NENHUMA, Instant.now(clock));
        novo.setUsuario(login);
        Paciente paciente = pacienteRepository.save(novo);
        logins.put(numero, login);
        pacientes.put(numero, paciente);

        Senha senha = new Senha(setor, paciente, numero, LocalDate.now(clock), Prioridade.NENHUMA,
            Instant.now(clock));
        senha.setStatus(StatusSenha.PRESENTE);
        senha.setCheckinEm(Instant.now(clock));
        senhas.put(numero, senhaRepository.save(senha));
    }

    private MvcResult enviar(String acao) throws Exception {
        return mockMvc.perform(post("/api/profissional/atendimentos/" + senhaChamadaId + "/" + acao)
                .header("Authorization", "Bearer " + token()))
            .andReturn();
    }

    private String token() {
        return jwtService.gerarToken(profissional);
    }

    private JsonNode corpo(MvcResult resultado) throws Exception {
        // Sem charset no Content-Type o MockMvc leria em ISO-8859-1 e estragaria os acentos.
        return objectMapper.readTree(resultado.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
