package br.uepb.filasus.fila;

/**
 * A recepção tentou marcar falta numa senha que não está CHAMADA ou que ainda não teve
 * 3 chamadas (US-12 - SCRUM-215).
 */
public class FaltaNaoPermitidaException extends RuntimeException {

    public FaltaNaoPermitidaException(String mensagem) {
        super(mensagem);
    }
}
