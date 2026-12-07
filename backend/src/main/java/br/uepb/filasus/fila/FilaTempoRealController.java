package br.uepb.filasus.fila;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Canal SSE da posição na fila (US-17 - SCRUM-192). Só o perfil PACIENTE acessa (SecurityConfig),
 * e só para a própria senha.
 *
 * O token vai no header Authorization, como nas outras rotas; por isso o front usa um cliente SSE
 * baseado em fetch, e não o EventSource do navegador, que não envia headers (SCRUM-193).
 */
@RestController
@RequestMapping("/api/paciente/senhas")
public class FilaTempoRealController {

    private final FilaTempoRealService filaTempoRealService;

    public FilaTempoRealController(FilaTempoRealService filaTempoRealService) {
        this.filaTempoRealService = filaTempoRealService;
    }

    @GetMapping(path = "/{senhaId}/eventos", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter acompanhar(@PathVariable Long senhaId, Authentication autenticacao) {
        // O "sub" do token é o id do usuário (JwtAuthenticationFilter).
        Long usuarioId = Long.valueOf(autenticacao.getName());
        return filaTempoRealService.abrir(usuarioId, senhaId);
    }

    // Os erros vão sem corpo: o cliente pediu text/event-stream e não aceitaria um JSON.

    @ExceptionHandler(SenhaDeOutroPacienteException.class)
    public ResponseEntity<Void> senhaDeOutroPaciente() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    @ExceptionHandler({SenhaNaoEncontradaException.class, PacienteNaoEncontradoException.class})
    public ResponseEntity<Void> naoEncontrada() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }
}
