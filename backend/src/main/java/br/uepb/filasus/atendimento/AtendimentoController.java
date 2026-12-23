package br.uepb.filasus.atendimento;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.uepb.filasus.fila.ProfissionalSemSetorException;
import br.uepb.filasus.fila.SenhaNaoEncontradaException;
import jakarta.validation.Valid;

/**
 * Iniciar e finalizar o atendimento (US-14 - SCRUM-167).
 * Só o perfil PROFISSIONAL acessa (/api/profissional/** no SecurityConfig).
 *
 * GET /{senhaId} devolve a senha e o atendimento, para a tela recuperar o paciente
 * depois de recarregar (SCRUM-168).
 *
 * GET /pendente devolve o paciente que o profissional chamou ou está atendendo e ainda não
 * finalizou, em qualquer computador (SCRUM-178, CT-US14-03): 200 com a senha e o atendimento,
 * ou 204 quando não há nada pendente.
 *
 * POST /{senhaId}/fim aceita, sem ser obrigatório, { "observacao": "..." } com no máximo
 * 500 caracteres (US-15 - SCRUM-186). Sem corpo, finaliza sem observação, como antes.
 *
 * Respostas:
 * - 200 com o atendimento e os horários gravados
 * - 400 quando a observação passa de 500 caracteres ou o corpo não é um JSON válido
 * - 403 para quem não é PROFISSIONAL (SecurityConfig)
 * - 404 quando a senha não existe ou é de outro setor
 * - 409 quando a senha não está na situação certa, por exemplo
 *   "Inicie o atendimento antes de finalizar" (Cenário 2), ou quando o profissional não tem setor
 */
@RestController
@RequestMapping("/api/profissional/atendimentos")
public class AtendimentoController {

    private final AtendimentoService atendimentoService;

    public AtendimentoController(AtendimentoService atendimentoService) {
        this.atendimentoService = atendimentoService;
    }

    /** Paciente chamado ou em atendimento que o profissional ainda não finalizou (SCRUM-178). */
    @GetMapping("/pendente")
    public ResponseEntity<SenhaEmAndamentoResponse> pendente(Authentication autenticacao) {
        return atendimentoService.pendente(Long.valueOf(autenticacao.getName()))
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Situação da senha chamada e do atendimento, para a tela recuperar depois de recarregar (SCRUM-168). */
    @GetMapping("/{senhaId}")
    public SenhaEmAndamentoResponse consultar(Authentication autenticacao, @PathVariable Long senhaId) {
        return atendimentoService.consultar(Long.valueOf(autenticacao.getName()), senhaId);
    }

    @PostMapping("/{senhaId}/inicio")
    public AtendimentoResponse iniciar(Authentication autenticacao, @PathVariable Long senhaId) {
        // O "sub" do token é o id do usuário (JwtAuthenticationFilter).
        return atendimentoService.iniciar(Long.valueOf(autenticacao.getName()), senhaId);
    }

    @PostMapping("/{senhaId}/fim")
    public AtendimentoResponse finalizar(Authentication autenticacao, @PathVariable Long senhaId,
                                         @Valid @RequestBody(required = false) FinalizarAtendimentoRequest request) {
        String observacao = request == null ? null : request.observacao();
        return atendimentoService.finalizar(Long.valueOf(autenticacao.getName()), senhaId, observacao);
    }

    /** Observação com mais de 500 caracteres (US-15). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> dadosInvalidos(MethodArgumentNotValidException exception) {
        FieldError erro = exception.getBindingResult().getFieldErrors().get(0);
        return ResponseEntity.badRequest().body(Map.of("campo", erro.getField(), "mensagem", erro.getDefaultMessage()));
    }

    /** Corpo que não é JSON, por exemplo texto solto no lugar de { "observacao": "..." }. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> corpoInvalido(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest().body(
            Map.of("mensagem", "Envie a observação no formato { \"observacao\": \"...\" }"));
    }

    @ExceptionHandler(SenhaNaoEncontradaException.class)
    public ResponseEntity<Map<String, String>> naoEncontrada(SenhaNaoEncontradaException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("mensagem", exception.getMessage()));
    }

    @ExceptionHandler({AtendimentoNaoPermitidoException.class, ProfissionalSemSetorException.class})
    public ResponseEntity<Map<String, String>> naoPermitido(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("mensagem", exception.getMessage()));
    }
}
