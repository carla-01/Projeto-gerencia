package br.uepb.filasus.auditoria;

import java.util.LinkedHashMap;
import java.util.Map;

import br.uepb.filasus.paciente.Paciente;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostUpdate;

/**
 * Anota os pacientes que o pedido atual leu, criou ou alterou (US20 - SCRUM-211). O JPA avisa
 * aqui sempre que um Paciente é carregado ou gravado, então uma rota nova que use dados de
 * paciente já entra no log sem mudar nada.
 *
 * Só anota entre iniciar() e encerrar(), chamados pelo AuditoriaInterceptor.
 */
public class ColetorDeAcessos {

    private static final ThreadLocal<Map<Long, AcaoAuditada>> ACESSOS = new ThreadLocal<>();

    static void iniciar() {
        ACESSOS.set(new LinkedHashMap<>());
    }

    /** Devolve os pacientes anotados (id e ação) e para de anotar. */
    static Map<Long, AcaoAuditada> encerrar() {
        Map<Long, AcaoAuditada> acessos = ACESSOS.get();
        ACESSOS.remove();
        return acessos == null ? Map.of() : acessos;
    }

    @PostLoad
    public void carregado(Paciente paciente) {
        anotar(paciente.getId(), AcaoAuditada.CONSULTAR);
    }

    @PostPersist
    public void criado(Paciente paciente) {
        anotar(paciente.getId(), AcaoAuditada.CRIAR);
    }

    @PostUpdate
    public void alterado(Paciente paciente) {
        anotar(paciente.getId(), AcaoAuditada.ALTERAR);
    }

    /** A ação mais forte fica: criar vence alterar, que vence consultar. */
    private static void anotar(Long pacienteId, AcaoAuditada acao) {
        Map<Long, AcaoAuditada> acessos = ACESSOS.get();
        if (acessos == null) {
            return;
        }
        AcaoAuditada anterior = acessos.get(pacienteId);
        if (anterior == AcaoAuditada.CRIAR || (anterior == AcaoAuditada.ALTERAR && acao == AcaoAuditada.CONSULTAR)) {
            return;
        }
        acessos.put(pacienteId, acao);
    }
}
