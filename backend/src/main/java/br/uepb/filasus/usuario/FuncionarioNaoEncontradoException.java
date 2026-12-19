package br.uepb.filasus.usuario;

/** US25: o id não é de um recepcionista nem de um profissional da UBS. */
public class FuncionarioNaoEncontradoException extends RuntimeException {

    public FuncionarioNaoEncontradoException() {
        super("Funcionário não encontrado");
    }
}
