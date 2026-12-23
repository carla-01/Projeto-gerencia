package br.uepb.filasus;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import br.uepb.filasus.auth.JwtService;
import br.uepb.filasus.usuario.Perfil;
import br.uepb.filasus.usuario.Usuario;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FilaSusApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void contextoSobe() {
        // Garante que a aplicação inicia com o perfil de teste.
    }

    /** SCRUM-176: o health responde sem login, só com o status, como diz o homologacao.txt. */
    @Test
    void healthCheckRespondeSemLogin() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            // Sem detalhes internos (banco, disco...): show-details=never.
            .andExpect(jsonPath("$.components").doesNotExist())
            .andExpect(jsonPath("$.details").doesNotExist());
    }

    /** SCRUM-176: só o /actuator/health foi liberado; o resto do actuator continua exigindo login. */
    @Test
    void outrasRotasDoActuatorExigemLogin() throws Exception {
        for (String rota : new String[] {"/actuator", "/actuator/env", "/actuator/beans", "/actuator/health/db"}) {
            mockMvc.perform(get(rota))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensagem").value("Não autenticado"));
        }
    }

    @Test
    void healthCheckComTokenValido() throws Exception {
        Usuario usuario = new Usuario("Gestor de Teste", "gestor@ubs.com", "cpf-hash", "cpf-cifrado", "hash", Perfil.GESTOR);
        String token = jwtService.gerarToken(usuario);

        mockMvc.perform(get("/actuator/health")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.components").doesNotExist());
    }

    /** Rota protegida: com o health público (SCRUM-176), o token inválido é testado em outra rota. */
    @Test
    void tokenInvalidoDevolveNaoAutenticado() throws Exception {
        mockMvc.perform(get("/api/paciente/senhas")
                .header("Authorization", "Bearer token-invalido"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.mensagem").value("Não autenticado"));
    }
}
