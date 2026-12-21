package br.uepb.filasus.fila;

/**
 * O profissional tentou chamar de novo uma senha que não pode mais ser chamada (US-12 - SCRUM-215):
 * ela não está CHAMADA, foi chamada por outro profissional ou já teve 3 chamadas.
 */
public class RechamadaNaoPermitidaException extends RuntimeException {

    public RechamadaNaoPermitidaException(String mensagem) {
        super(mensagem);
    }
}
