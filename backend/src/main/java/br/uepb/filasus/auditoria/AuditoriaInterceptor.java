package br.uepb.filasus.auditoria;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import br.uepb.filasus.fila.SenhaRepository;
import br.uepb.filasus.paciente.PacienteRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Grava o log de cada pedido que usou dados de paciente (US20 - SCRUM-211): usuário, data,
 * hora, ação e paciente afetado.
 *
 * O que entra no log:
 * - todo acesso da equipe (recepção, profissional e gestor);
 * - o autocadastro e as alterações feitas pelo próprio paciente.
 * A consulta do paciente aos próprios dados não entra: a tela dele consulta a fila a cada
 * poucos segundos, e não é acesso de outra pessoa.
 *
 * Pedido recusado (4xx ou 5xx) não grava nada.
 */
@Component
public class AuditoriaInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaInterceptor.class);

    private final RegistroAuditoriaRepository registros;
    private final PacienteRepository pacientes;
    private final SenhaRepository senhas;
    private final Clock clock;

    public AuditoriaInterceptor(RegistroAuditoriaRepository registros, PacienteRepository pacientes,
                                SenhaRepository senhas, Clock clock) {
        this.registros = registros;
        this.pacientes = pacientes;
        this.senhas = senhas;
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        ColetorDeAcessos.iniciar();
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception exception) {
        Map<Long, AcaoAuditada> acessos = ColetorDeAcessos.encerrar();
        if (exception != null || response.getStatus() >= 400) {
            return;
        }
        acessos = incluirDonoDaSenha(request, acessos);
        if (acessos.isEmpty()) {
            return;
        }

        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        Long usuarioLogado = idDoUsuario(autenticacao);
        boolean ehPaciente = usuarioLogado != null && autenticacao.getAuthorities().stream()
            .anyMatch(autoridade -> autoridade.getAuthority().equals("ROLE_PACIENTE"));
        String metodo = request.getMethod();
        Instant agora = clock.instant();

        acessos.forEach((pacienteId, anotada) -> {
            AcaoAuditada acao = anotada;
            // Mudança na senha (check-in, chamada, atendimento...) é alteração de dado do paciente,
            // mesmo que o cadastro dele tenha sido só lido. A busca do check-in é POST, mas só lê.
            if (acao == AcaoAuditada.CONSULTAR && !"GET".equals(metodo)
                    && !request.getRequestURI().endsWith("/busca")) {
                acao = AcaoAuditada.ALTERAR;
            }
            if (ehPaciente && acao == AcaoAuditada.CONSULTAR) {
                return;
            }
            // No autocadastro ainda não há login: quem agiu é o próprio paciente criado.
            Long usuarioId = usuarioLogado != null ? usuarioLogado : loginDoPaciente(pacienteId);
            if (usuarioId != null) {
                gravar(new RegistroAuditoria(usuarioId, pacienteId, acao, request.getRemoteAddr(), agora));
            }
        });
    }

    /**
     * Prioridade e falta mudam a senha sem ler o cadastro do paciente. Nas alterações de
     * uma senha, o dono dela entra no log mesmo assim.
     */
    private Map<Long, AcaoAuditada> incluirDonoDaSenha(HttpServletRequest request, Map<Long, AcaoAuditada> acessos) {
        Object variaveis = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if ("GET".equals(request.getMethod()) || !(variaveis instanceof Map<?, ?> caminho)
                || caminho.get("senhaId") == null) {
            return acessos;
        }
        Map<Long, AcaoAuditada> completos = new LinkedHashMap<>(acessos);
        senhas.findById(Long.valueOf(caminho.get("senhaId").toString()))
            .ifPresent(senha -> completos.putIfAbsent(senha.getPaciente().getId(), AcaoAuditada.ALTERAR));
        return completos;
    }

    /** O "sub" do token é o id do usuário. Sem login, o principal é o texto "anonymousUser". */
    private static Long idDoUsuario(Authentication autenticacao) {
        if (autenticacao == null || !autenticacao.getName().matches("\\d+")) {
            return null;
        }
        return Long.valueOf(autenticacao.getName());
    }

    private Long loginDoPaciente(Long pacienteId) {
        return pacientes.findById(pacienteId)
            .map(paciente -> paciente.getUsuario() == null ? null : paciente.getUsuario().getId())
            .orElse(null);
    }

    /** A resposta já foi enviada: se a gravação falhar, o erro vai para o log da aplicação. */
    private void gravar(RegistroAuditoria registro) {
        try {
            registros.save(registro);
        } catch (RuntimeException e) {
            log.error("Falha ao gravar a auditoria do paciente id={} (usuário id={}, ação {})",
                registro.getPacienteId(), registro.getUsuarioId(), registro.getAcao(), e);
        }
    }
}
