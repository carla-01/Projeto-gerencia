package br.uepb.filasus.fila;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Chamar próximo" do profissional de saúde (US-13 - SCRUM-162).
 * Só o perfil PROFISSIONAL acessa (/api/profissional/** no SecurityConfig).
 *
 * Respostas:
 * - 200 com a senha chamada, ou com "Não há pacientes aguardando" quando não há ninguém presente
 * - 409 quando o profissional não tem setor ou ainda não finalizou o paciente que chamou
 *   (SCRUM-178, CT-US14-04)
 *
 * "Chamar novamente" (US-12 - SCRUM-215), POST /api/profissional/chamadas/{senhaId}/novamente:
 * - 200 com a senha e a quantidade de chamadas
 * - 404 quando a senha não existe
 * - 409 quando a senha não está CHAMADA, foi chamada por outro profissional ou já teve 3 chamadas
 */
@RestController
@RequestMapping("/api/profissional")
public class ChamadaController {

    private final ChamadaService chamadaService;

    public ChamadaController(ChamadaService chamadaService) {
        this.chamadaService = chamadaService;
    }

    @PostMapping("/chamadas")
    public ChamadaResponse chamarProximo(Authentication autenticacao) {
        // O "sub" do token é o id do usuário (JwtAuthenticationFilter).
        Long profissionalId = Long.valueOf(autenticacao.getName());
        return chamadaService.chamarProximo(profissionalId);
    }

    @PostMapping("/chamadas/{senhaId}/novamente")
    public ChamadaResponse chamarDeNovo(@PathVariable Long senhaId, Authentication autenticacao) {
        Long profissionalId = Long.valueOf(autenticacao.getName());
        return chamadaService.chamarDeNovo(senhaId, profissionalId);
    }

    @ExceptionHandler(SenhaNaoEncontradaException.class)
    public ResponseEntity<Map<String, String>> naoEncontrada(SenhaNaoEncontradaException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("mensagem", exception.getMessage()));
    }

    @ExceptionHandler({ProfissionalSemSetorException.class, AtendimentoPendenteException.class,
        RechamadaNaoPermitidaException.class})
    public ResponseEntity<Map<String, String>> naoPodeChamar(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("mensagem", exception.getMessage()));
    }
}
