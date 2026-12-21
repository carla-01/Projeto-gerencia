package br.uepb.filasus.bdd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.fila.Senha;
import br.uepb.filasus.fila.SenhaRepository;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;
import io.cucumber.java.After;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Entao;
import io.cucumber.java.pt.Quando;

/**
 * Passos da US12 - Remover faltosos (SCRUM-52), pelos endpoints das SCRUM-215 e SCRUM-216.
 * O profissional, o paciente e a primeira chamada vêm dos passos de ChamadaSteps (US13).
 * Dados fictícios.
 */
public class FaltaSteps {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ProtecaoCpf protecaoCpf;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private SenhaRepository senhaRepository;

    /** Passos da US13 do mesmo cenário: profissional e logins dos pacientes. */
    @Autowired
    private ChamadaSteps chamada;

    private Usuario recepcionista;
    private MvcResult resposta;

    @After
    public void limparDados() {
        if (recepcionista != null) {
            usuarioRepository.delete(recepcionista);
        }
    }

    @Dado("que o profissional chamou a senha número {int} mais {int} vez(es)")
    public void oProfissionalChamouDeNovo(int numero, int vezes) throws Exception {
        Long senhaId = senha(numero).getId();
        for (int i = 0; i < vezes; i++) {
            MvcResult chamadaDeNovo = mockMvc.perform(post("/api/profissional/chamadas/" + senhaId + "/novamente")
                    .header("Authorization", "Bearer " + jwtService.gerarToken(chamada.profissional())))
                .andReturn();
            assertEquals(200, chamadaDeNovo.getResponse().getStatus());
        }
    }

    @Quando("a recepção registra a falta da senha número {int}")
    public void aRecepcaoRegistraAFalta(int numero) throws Exception {
        resposta = mockMvc.perform(put("/api/recepcao/senhas/" + senha(numero).getId() + "/falta")
                .header("Authorization", "Bearer " + jwtService.gerarToken(recepcionista())))
            .andReturn();
    }

    @Entao("a situação da senha número {int} é/continua {string}")
    public void aSituacaoDaSenhaE(int numero, String situacao) {
        assertEquals(situacao, senha(numero).getStatus().name());
    }

    @Entao("a recepção recebe o aviso {string}")
    public void aRecepcaoVeOAviso(String mensagem) throws Exception {
        assertEquals(409, resposta.getResponse().getStatus());
        assertEquals(mensagem, corpo(resposta).get("mensagem").asText());
    }

    @E("a senha número {int} não aparece na fila do dia da recepção")
    public void naoApareceNaFilaDaRecepcao(int numero) throws Exception {
        assertFalse(estaNaFilaDaRecepcao(numero));
    }

    @E("a senha número {int} aparece na fila do dia da recepção")
    public void apareceNaFilaDaRecepcao(int numero) throws Exception {
        assertTrue(estaNaFilaDaRecepcao(numero));
    }

    @E("o paciente da senha número {int} não tem mais senha ativa")
    public void oPacienteNaoTemSenhaAtiva(int numero) throws Exception {
        MvcResult minhasSenhas = mockMvc.perform(get("/api/paciente/senhas")
                .header("Authorization", "Bearer " + jwtService.gerarToken(chamada.loginDoPaciente(numero))))
            .andReturn();
        assertEquals(200, minhasSenhas.getResponse().getStatus());
        assertEquals(0, corpo(minhasSenhas).size());
    }

    /** Recepcionista criada na primeira vez que o cenário precisa dela. */
    private Usuario recepcionista() {
        if (recepcionista == null) {
            recepcionista = usuarioRepository.save(new Usuario("Recepcionista Fictícia", "falta.bdd@exemplo.test",
                protecaoCpf.hash("cpf-recepcao-bdd-us12"), protecaoCpf.cifrar("39053344705"), "hash",
                Perfil.RECEPCIONISTA));
        }
        return recepcionista;
    }

    private Senha senha(int numero) {
        return senhaRepository.findAll().stream()
            .filter(senha -> senha.getNumero() == numero)
            .findFirst()
            .orElseThrow();
    }

    private boolean estaNaFilaDaRecepcao(int numero) throws Exception {
        MvcResult fila = mockMvc.perform(get("/api/recepcao/fila")
                .header("Authorization", "Bearer " + jwtService.gerarToken(recepcionista())))
            .andReturn();
        assertEquals(200, fila.getResponse().getStatus());
        for (JsonNode item : corpo(fila).get("fila")) {
            if (item.get("numero").asInt() == numero) {
                return true;
            }
        }
        return false;
    }

    private JsonNode corpo(MvcResult resultado) throws Exception {
        // Sem charset no Content-Type o MockMvc leria em ISO-8859-1 e estragaria os acentos.
        return objectMapper.readTree(resultado.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
