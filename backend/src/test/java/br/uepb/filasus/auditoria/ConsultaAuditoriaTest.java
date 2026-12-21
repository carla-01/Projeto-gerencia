package br.uepb.filasus.auditoria;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.lgpd.ProtecaoCpf;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/** Consulta do log pelo gestor (US20 - SCRUM-212). Dados fictícios. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ConsultaAuditoriaTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ProtecaoCpf protecaoCpf;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private RegistroAuditoriaRepository registroRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private Usuario gestor;
    private Usuario recepcionista;
    private Usuario profissional;

    @BeforeEach
    void criarDados() {
        // Limpeza direta no banco de teste: a aplicação não tem como apagar o log.
        jdbc.update("delete from auditoria_acesso");
        gestor = salvarUsuario("Gestora Fictícia", "gestor", Perfil.GESTOR);
        recepcionista = salvarUsuario("Recepção Fictícia", "recepcao", Perfil.RECEPCIONISTA);
        profissional = salvarUsuario("Profissional Fictício", "profissional", Perfil.PROFISSIONAL);
        // 09/11 às 23:30 e 10/11 às 09:00 no horário da UBS (UTC-3).
        registrar(recepcionista, AcaoAuditada.CRIAR, "2026-11-10T02:30:00Z");
        registrar(profissional, AcaoAuditada.CONSULTAR, "2026-11-10T12:00:00Z");
    }

    @AfterEach
    void limparDados() {
        jdbc.update("delete from auditoria_acesso");
        usuarioRepository.delete(gestor);
        usuarioRepository.delete(recepcionista);
        usuarioRepository.delete(profissional);
    }

    private Usuario salvarUsuario(String nome, String apelido, Perfil perfil) {
        return usuarioRepository.save(new Usuario(nome, apelido + ".consulta@exemplo.test",
            protecaoCpf.hash("cpf-consulta-" + apelido), "cifrado", "hash", perfil));
    }

    private void registrar(Usuario usuario, AcaoAuditada acao, String quando) {
        // Número de paciente qualquer: a consulta do log não depende do cadastro dele.
        registroRepository.save(new RegistroAuditoria(usuario.getId(), 1L, acao, "127.0.0.1", Instant.parse(quando)));
    }

    private String token(Usuario usuario) {
        return "Bearer " + jwtService.gerarToken(usuario);
    }

    @Test
    void gestorVeUsuarioDataHoraEAcaoDoMaisNovoParaOMaisAntigo() throws Exception {
        mockMvc.perform(get("/api/gestor/auditoria").header("Authorization", token(gestor)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].usuario").value("Profissional Fictício"))
            .andExpect(jsonPath("$[0].ocorridoEm").value("2026-11-10T12:00:00Z"))
            .andExpect(jsonPath("$[0].acao").value("CONSULTAR"))
            .andExpect(jsonPath("$[1].usuario").value("Recepção Fictícia"));
    }

    @Test
    void filtraPorPeriodoNoHorarioDaUbs() throws Exception {
        mockMvc.perform(get("/api/gestor/auditoria?de=2026-11-09&ate=2026-11-09")
                .header("Authorization", token(gestor)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].acao").value("CRIAR"));
    }

    @Test
    void filtraPorUsuario() throws Exception {
        mockMvc.perform(get("/api/gestor/auditoria?usuarioId=" + recepcionista.getId())
                .header("Authorization", token(gestor)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].usuario").value("Recepção Fictícia"));
    }

    @Test
    void listaQuemApareceNoLogEmOrdemAlfabetica() throws Exception {
        mockMvc.perform(get("/api/gestor/auditoria/usuarios").header("Authorization", token(gestor)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].nome").value("Profissional Fictício"))
            .andExpect(jsonPath("$[1].nome").value("Recepção Fictícia"));
    }

    @Test
    void outrosPerfisRecebem403() throws Exception {
        mockMvc.perform(get("/api/gestor/auditoria").header("Authorization", token(recepcionista)))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/gestor/auditoria/usuarios").header("Authorization", token(profissional)))
            .andExpect(status().isForbidden());
    }

    @Test
    void naoExisteComoEditarNemApagar() throws Exception {
        mockMvc.perform(put("/api/gestor/auditoria").header("Authorization", token(gestor)))
            .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(delete("/api/gestor/auditoria").header("Authorization", token(gestor)))
            .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(delete("/api/gestor/auditoria/1").header("Authorization", token(gestor)))
            .andExpect(status().isNotFound());
    }
}
