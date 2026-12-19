package br.uepb.filasus.usuario;

/** Cenário 2 da US25: o gestor tentou remover o próprio usuário. */
public class RemoverProprioAcessoException extends RuntimeException {

    public RemoverProprioAcessoException() {
        super("Você não pode remover o seu próprio acesso");
    }
}
