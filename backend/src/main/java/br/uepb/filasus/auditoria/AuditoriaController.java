package br.uepb.filasus.auditoria;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import br.uepb.filasus.usuario.Usuario;
import br.uepb.filasus.usuario.UsuarioRepository;

/**
 * Consulta do log de acessos (US20 - SCRUM-212), só para o gestor. Só existem rotas GET: o
 * log não tem como ser editado nem apagado pela API.
 */
@RestController
@RequestMapping("/api/gestor/auditoria")
public class AuditoriaController {

    /** Máximo de linhas por consulta; para ver as mais antigas, o gestor filtra o período. */
    static final int LIMITE = 500;

    private final ConsultaAuditoriaRepository registros;
    private final UsuarioRepository usuarios;
    private final Clock clock;

    public AuditoriaController(ConsultaAuditoriaRepository registros, UsuarioRepository usuarios, Clock clock) {
        this.registros = registros;
        this.usuarios = usuarios;
        this.clock = clock;
    }

    /** de e ate são datas no fuso da UBS, e o dia "ate" entra no resultado. */
    @GetMapping
    public List<RegistroAuditoriaResponse> consultar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
            @RequestParam(required = false) Long usuarioId) {
        Instant inicio = de == null ? Instant.EPOCH : inicioDoDia(de);
        Instant fim = ate == null ? inicioDoDia(LocalDate.of(9999, 1, 1)) : inicioDoDia(ate.plusDays(1));
        Pageable limite = PageRequest.of(0, LIMITE);
        List<RegistroAuditoria> encontrados = usuarioId == null
            ? registros.doPeriodo(inicio, fim, limite)
            : registros.doPeriodoEDoUsuario(inicio, fim, usuarioId, limite);

        Map<Long, Usuario> autores = porId(encontrados.stream().map(RegistroAuditoria::getUsuarioId).toList());
        return encontrados.stream().map(registro -> {
            Usuario autor = autores.get(registro.getUsuarioId());
            return new RegistroAuditoriaResponse(registro.getId(), registro.getUsuarioId(),
                autor == null ? null : autor.getNome(), autor == null ? null : autor.getPerfil(),
                registro.getOcorridoEm(), registro.getAcao(), registro.getPacienteId());
        }).toList();
    }

    /** Quem aparece no log, em ordem alfabética, para o filtro. */
    @GetMapping("/usuarios")
    public List<UsuarioDoLogResponse> usuariosDoLog() {
        return usuarios.findAllById(registros.usuariosComRegistro()).stream()
            .sorted(Comparator.comparing(Usuario::getNome, String.CASE_INSENSITIVE_ORDER))
            .map(usuario -> new UsuarioDoLogResponse(usuario.getId(), usuario.getNome(), usuario.getPerfil()))
            .toList();
    }

    private Instant inicioDoDia(LocalDate dia) {
        return dia.atStartOfDay(clock.getZone()).toInstant();
    }

    private Map<Long, Usuario> porId(List<Long> ids) {
        return usuarios.findAllById(ids).stream().collect(Collectors.toMap(Usuario::getId, Function.identity()));
    }
}
