package br.uepb.filasus.fila;

/**
 * O profissional tentou chamar o próximo com um paciente chamado ou em atendimento que ele ainda
 * não finalizou (SCRUM-178, CT-US14-04). Sem esta trava, o paciente anterior ficava preso em
 * CHAMADA ou EM_ATENDIMENTO e não podia tirar outra senha no dia.
 */
public class AtendimentoPendenteException extends RuntimeException {

    public AtendimentoPendenteException(int numeroDaSenha) {
        super("Você ainda não finalizou o atendimento da senha " + String.format("%03d", numeroDaSenha)
            + ". Inicie ou finalize esse atendimento antes de chamar o próximo");
    }
}
