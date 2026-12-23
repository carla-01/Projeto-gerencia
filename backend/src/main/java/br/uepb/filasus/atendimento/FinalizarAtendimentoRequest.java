package br.uepb.filasus.atendimento;

import jakarta.validation.constraints.Size;

/**
 * Corpo opcional do POST /api/profissional/atendimentos/{senhaId}/fim (US-15 - SCRUM-186).
 *
 * A observação é opcional: o profissional pode finalizar sem corpo, como na US-14.
 * Exemplo: { "observacao": "Retorno em 30 dias" }
 */
public record FinalizarAtendimentoRequest(
    @Size(max = Atendimento.TAMANHO_MAXIMO_OBSERVACAO,
        message = "A observação deve ter no máximo 500 caracteres") String observacao
) {

    /** A observação pode ter informação de saúde: não aparece em log. */
    @Override
    public String toString() {
        return "FinalizarAtendimentoRequest[observacao=" + (observacao == null ? "ausente" : "informada") + "]";
    }
}
