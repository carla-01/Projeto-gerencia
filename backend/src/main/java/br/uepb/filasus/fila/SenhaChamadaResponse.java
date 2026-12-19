package br.uepb.filasus.fila;

import java.time.Instant;

import br.uepb.filasus.paciente.Prioridade;

/** Senha que o profissional acabou de chamar (US-13), com quantas vezes já foi chamada (US-12). */
public record SenhaChamadaResponse(Long id, int numero, String servico, String nomePaciente,
                                   Prioridade prioridade, StatusSenha status, Instant chamadaEm,
                                   int quantidadeChamadas) {

    public SenhaChamadaResponse(Senha senha) {
        this(senha.getId(), senha.getNumero(), senha.getServico().getNome(), senha.getPaciente().getNome(),
            senha.getPrioridadeAplicada(), senha.getStatus(), senha.getChamadaEm(), senha.getQuantidadeChamadas());
    }
}
