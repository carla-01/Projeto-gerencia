package br.uepb.filasus.fila;

import java.time.LocalDate;

/**
 * Senha do paciente com a posição na fila e quantas pessoas estão na frente (US-07).
 *
 * estimativaMinutos é a espera estimada (US-16 - SCRUM-189). Vem nula quando não há o que
 * estimar: nenhum atendimento finalizado hoje no serviço ou senha que já saiu da espera.
 */
public record PosicaoFilaResponse(Long id, int numero, String servico, LocalDate data, StatusSenha status,
                                  int posicao, int pessoasAFrente, Integer estimativaMinutos) {

    public PosicaoFilaResponse(Senha senha, int pessoasAFrente, Integer estimativaMinutos) {
        this(senha.getId(), senha.getNumero(), senha.getServico().getNome(), senha.getDataRef(),
            senha.getStatus(), pessoasAFrente + 1, pessoasAFrente, estimativaMinutos);
    }

    /** Senha chamada ou em atendimento: não está mais esperando, então não tem posição (US-13). */
    public static PosicaoFilaResponse foraDaFila(Senha senha) {
        return new PosicaoFilaResponse(senha.getId(), senha.getNumero(), senha.getServico().getNome(),
            senha.getDataRef(), senha.getStatus(), 0, 0, null);
    }
}
