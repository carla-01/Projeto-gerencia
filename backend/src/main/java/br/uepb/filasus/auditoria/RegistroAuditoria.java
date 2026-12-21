package br.uepb.filasus.auditoria;

import java.time.Instant;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Um acesso a dados de paciente (US20 - SCRUM-211). Tabela "auditoria_acesso" do DER.
 *
 * O registro só é incluído: a entidade é imutável, não tem setters e, no PostgreSQL, um
 * gatilho recusa UPDATE, DELETE e TRUNCATE (docs/devops/banco/07-auditoria-somente-inclusao.sql).
 *
 * Usuário e paciente são guardados só pelo id: o registro não muda quando o cadastro muda.
 */
@Entity
@Immutable
@Table(name = "auditoria_acesso")
public class RegistroAuditoria {

    static final String ENTIDADE_PACIENTE = "paciente";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "usuario_id", nullable = false, updatable = false)
    private Long usuarioId;

    @Column(name = "paciente_id", updatable = false)
    private Long pacienteId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private AcaoAuditada acao;

    @Column(nullable = false, length = 40, updatable = false)
    private String entidade;

    @Column(name = "entidade_id", nullable = false, updatable = false)
    private Long entidadeId;

    @Column(name = "ip_origem", length = 45, updatable = false)
    private String ipOrigem;

    @Column(name = "ocorrido_em", nullable = false, updatable = false)
    private Instant ocorridoEm;

    /** Construtor vazio exigido pelo JPA. */
    protected RegistroAuditoria() {
    }

    public RegistroAuditoria(Long usuarioId, Long pacienteId, AcaoAuditada acao, String ipOrigem, Instant ocorridoEm) {
        this.usuarioId = usuarioId;
        this.pacienteId = pacienteId;
        this.acao = acao;
        this.entidade = ENTIDADE_PACIENTE;
        this.entidadeId = pacienteId;
        this.ipOrigem = ipOrigem;
        this.ocorridoEm = ocorridoEm;
    }

    public Long getId() {
        return id;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public Long getPacienteId() {
        return pacienteId;
    }

    public AcaoAuditada getAcao() {
        return acao;
    }

    public Instant getOcorridoEm() {
        return ocorridoEm;
    }
}
