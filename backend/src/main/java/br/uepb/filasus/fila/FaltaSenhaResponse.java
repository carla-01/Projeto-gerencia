package br.uepb.filasus.fila;

/** Senha que a recepção marcou como faltosa (US-12 - SCRUM-215). */
public record FaltaSenhaResponse(Long id, int numero, String servico, StatusSenha status, int quantidadeChamadas) {

    public FaltaSenhaResponse(Senha senha) {
        this(senha.getId(), senha.getNumero(), senha.getServico().getNome(), senha.getStatus(),
            senha.getQuantidadeChamadas());
    }
}
