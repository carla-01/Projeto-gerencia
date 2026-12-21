package br.uepb.filasus.usuario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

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

/**
 * Back-end da US25 - SCRUM-218: o gestor remove o acesso de recepcionistas e profissionais.
 * O funcionário fica inativo: não entra, o token dele deixa de valer e ele sai da lista,
 * mas o registro e os atendimentos continuam. Dados fictícios.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RemocaoFuncionarioControllerTest {

    private static final String ROTA = "/api/gestor/funcionarios";
    private static final String SENHA = "inicial123";
    private static final String SETOR = "Setor Teste US25";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ProtecaoCpf protecaoCpf;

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
    private Usuario recepcionista;
    private Usuario profissional;
    private Servico setor;

    @BeforeEach
    void prepararDados() {
        limparDados();
        setor = servicoRepository.save(new Servico(SETOR));
        gestor = salvar("Gestora Fictícia", "gestora.us25@exemplo.test", "11144477735", Perfil.GESTOR);
        recepcionista = salvar("Recepcionista Fictícia", "recepcao.us25@exemplo.test", "52998224725",
            Perfil.RECEPCIONISTA);
        Usuario novoProfissional = new Usuario("Profissional Fictício", "profissional.us25@exemplo.test",
            protecaoCpf.hash("15350946056"), protecaoCpf.cifrar("15350946056"), passwordEncoder.encode(SENHA),
            Perfil.PROFISSIONAL);
        novoProfissional.getSetores().add(setor);
        profissional = usuarioRepository.save(novoProfissional);
    }

    /** Apaga só o que a classe criou: atendimento e senha antes do paciente e do profissional. */
    @AfterEach
    void limparDados() {
        atendimentoRepository.deleteAll();
        senhaRepository.deleteAll();
        pacienteRepository.deleteAll();
        usuarioRepository.deleteAll();
        servicoRepository.findByNome(SETOR).ifPresent(servicoRepository::delete);
    }

    // Cenário 1: Remoção com sucesso

    @Test
    void gestorRemoveORecepcionistaQueFicaInativo() throws Exception {
        remover(gestor, recepcionista.getId())
            .andExpect(status().isNoContent());

        Usuario salvo = usuarioRepository.findById(recepcionista.getId()).orElseThrow();
        assertFalse(salvo.isAtivo());
        assertEquals("recepcao.us25@exemplo.test", salvo.getEmail());
    }

    @Test
    void funcionarioRemovidoNaoConsegueEntrar() throws Exception {
        remover(gestor, recepcionista.getId())
            .andExpect(status().isNoContent());

        mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"recepcao.us25@exemplo.test\",\"senha\":\"" + SENHA + "\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenEmitidoAntesDaRemocaoDeixaDeValer() throws Exception {
        String tokenDoProfissional = "Bearer " + jwtService.gerarToken(profissional);
        mockMvc.perform(get("/api/profissional/atendimentos/pendente").header("Authorization", tokenDoProfissional))
            .andExpect(status().is2xxSuccessful());

        remover(gestor, profissional.getId())
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/profissional/atendimentos/pendente").header("Authorization", tokenDoProfissional))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void funcionarioRemovidoSaiDaListaDeAtivos() throws Exception {
        remover(gestor, recepcionista.getId())
            .andExpect(status().isNoContent());

        mockMvc.perform(get(ROTA).header("Authorization", token(gestor)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].nome").value("Gestora Fictícia"))
            .andExpect(jsonPath("$[1].nome").value("Profissional Fictício"));
    }

    @Test
    void atendimentosDoProfissionalRemovidoContinuamLigadosAEle() throws Exception {
        Paciente paciente = pacienteRepository.save(new Paciente("Paciente Fictício", protecaoCpf.hash("27493186050"),
            protecaoCpf.cifrar("27493186050"), Prioridade.NENHUMA, Instant.now()));
        Senha senha = new Senha(setor, paciente, 1, LocalDate.now(), Prioridade.NENHUMA, Instant.now());
        senha.setStatus(StatusSenha.ATENDIDA);
        senha = senhaRepository.save(senha);
        Atendimento atendimento = atendimentoRepository.save(new Atendimento(senha, profissional, Instant.now()));

        remover(gestor, profissional.getId())
            .andExpect(status().isNoContent());

        Atendimento salvo = atendimentoRepository.findById(atendimento.getId()).orElseThrow();
        assertEquals(profissional.getId(), salvo.getProfissional().getId());
        assertEquals(1, atendimentoRepository.count());
    }

    @Test
    void removerDeNovoNaoMudaNada() throws Exception {
        remover(gestor, recepcionista.getId())
            .andExpect(status().isNoContent());
        remover(gestor, recepcionista.getId())
            .andExpect(status().isNoContent());

        assertFalse(usuarioRepository.findById(recepcionista.getId()).orElseThrow().isAtivo());
    }

    // Cenário 2: Remover o próprio acesso

    @Test
    void gestorNaoRemoveOProprioAcesso() throws Exception {
        remover(gestor, gestor.getId())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.mensagem").value("Você não pode remover o seu próprio acesso"));

        assertTrue(usuarioRepository.findById(gestor.getId()).orElseThrow().isAtivo());
    }

    // Só recepcionistas e profissionais

    @Test
    void pacienteOutroGestorOuIdInexistenteRecebem404() throws Exception {
        Usuario paciente = salvar("Paciente Fictício", "paciente.us25@exemplo.test", "27493186050", Perfil.PACIENTE);
        Usuario outroGestor = salvar("Outra Gestora", "gestora2.us25@exemplo.test", "61839205740", Perfil.GESTOR);

        for (Long id : new Long[] {paciente.getId(), outroGestor.getId(), 999_999L}) {
            remover(gestor, id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensagem").value("Funcionário não encontrado"));
        }

        assertTrue(usuarioRepository.findById(paciente.getId()).orElseThrow().isAtivo());
        assertTrue(usuarioRepository.findById(outroGestor.getId()).orElseThrow().isAtivo());
    }

    // Controle de acesso: rota só do GESTOR

    @Test
    void outrosPerfisRecebem403ENadaMuda() throws Exception {
        for (Usuario logado : new Usuario[] {recepcionista, profissional}) {
            remover(logado, recepcionista.getId().equals(logado.getId()) ? profissional.getId() : recepcionista.getId())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensagem").value("Acesso não permitido"));
        }

        assertTrue(usuarioRepository.findById(recepcionista.getId()).orElseThrow().isAtivo());
        assertTrue(usuarioRepository.findById(profissional.getId()).orElseThrow().isAtivo());
    }

    @Test
    void semTokenRecebe401() throws Exception {
        mockMvc.perform(delete(ROTA + "/" + recepcionista.getId()))
            .andExpect(status().isUnauthorized());

        assertTrue(usuarioRepository.findById(recepcionista.getId()).orElseThrow().isAtivo());
    }

    private ResultActions remover(Usuario logado, Long id) throws Exception {
        return mockMvc.perform(delete(ROTA + "/" + id).header("Authorization", token(logado)));
    }

    private String token(Usuario usuario) {
        return "Bearer " + jwtService.gerarToken(usuario);
    }

    private Usuario salvar(String nome, String email, String cpf, Perfil perfil) {
        return usuarioRepository.save(new Usuario(nome, email, protecaoCpf.hash(cpf), protecaoCpf.cifrar(cpf),
            passwordEncoder.encode(SENHA), perfil));
    }
}
