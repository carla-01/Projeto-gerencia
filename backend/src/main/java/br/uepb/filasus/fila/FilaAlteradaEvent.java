package br.uepb.filasus.fila;

/**
 * A fila de um serviço mudou (US-17 - SCRUM-192): entrada, cancelamento, check-in, prioridade,
 * chamada, início ou fim do atendimento. O FilaTempoRealService manda a posição nova para os
 * pacientes conectados a esse serviço depois que a transação é gravada.
 */
public record FilaAlteradaEvent(Long servicoId) {
}
