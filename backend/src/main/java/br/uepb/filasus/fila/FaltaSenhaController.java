package br.uepb.filasus.fila;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Falta marcada pela recepção (US-12 - SCRUM-215).
 * Só o perfil RECEPCIONISTA acessa (/api/recepcao/** no SecurityConfig): 403 para os outros.
 *
 * Respostas:
 * - 200 com a senha na situação FALTOSO
 * - 404 quando a senha não existe
 * - 409 quando a senha não está CHAMADA ou ainda não teve 3 chamadas
 */
@RestController
@RequestMapping("/api/recepcao/senhas")
public class FaltaSenhaController {

    private final FaltaSenhaService faltaSenhaService;

    public FaltaSenhaController(FaltaSenhaService faltaSenhaService) {
        this.faltaSenhaService = faltaSenhaService;
    }

    @PutMapping("/{senhaId}/falta")
    public FaltaSenhaResponse marcar(@PathVariable Long senhaId, Authentication autenticacao) {
        // O "sub" do token é o id do usuário (JwtAuthenticationFilter).
        Long recepcionistaId = Long.valueOf(autenticacao.getName());
        return faltaSenhaService.marcar(senhaId, recepcionistaId);
    }

    @ExceptionHandler(SenhaNaoEncontradaException.class)
    public ResponseEntity<Map<String, String>> naoEncontrada(SenhaNaoEncontradaException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("mensagem", exception.getMessage()));
    }

    @ExceptionHandler(FaltaNaoPermitidaException.class)
    public ResponseEntity<Map<String, String>> naoPermitida(FaltaNaoPermitidaException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("mensagem", exception.getMessage()));
    }
}
