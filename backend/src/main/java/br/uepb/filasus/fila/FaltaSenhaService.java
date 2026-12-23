package br.uepb.filasus.fila;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Falta marcada pela recepção (US-12 - SCRUM-215).
 *
 * Só vale para a senha CHAMADA que o profissional já chamou 3 vezes sem o paciente aparecer.
 * A senha passa para FALTOSO, sai da fila e entra nos indicadores (US-19). O profissional que
 * chamou fica livre para chamar o próximo, porque a senha deixa de estar pendente.
 */
@Service
public class FaltaSenhaService {

    static final String MENSAGEM_SO_CHAMADA = "Só é possível marcar falta em uma senha chamada que ainda não foi atendida";

    private static final Logger log = LoggerFactory.getLogger(FaltaSenhaService.class);

    private final SenhaRepository senhaRepository;
    private final ApplicationEventPublisher eventos;

    public FaltaSenhaService(SenhaRepository senhaRepository, ApplicationEventPublisher eventos) {
        this.senhaRepository = senhaRepository;
        this.eventos = eventos;
    }

    /** Marca a senha como faltosa. recepcionistaId vem do token e só vai para o log. */
    @Transactional
    public FaltaSenhaResponse marcar(Long senhaId, Long recepcionistaId) {
        int alteradas = senhaRepository.marcarFaltaSePermitido(senhaId);
        Senha senha = senhaRepository.findById(senhaId).orElseThrow(SenhaNaoEncontradaException::new);
        if (alteradas == 0) {
            throw new FaltaNaoPermitidaException(motivoDaRecusa(senha));
        }
        // A senha sai da fila do serviço (US-17).
        eventos.publishEvent(new FilaAlteradaEvent(senha.getServico().getId()));
        log.info("Senha id={} marcada como faltosa pela recepcionista id={} ({} chamadas)",
            senha.getId(), recepcionistaId, senha.getQuantidadeChamadas());
        return new FaltaSenhaResponse(senha);
    }

    /** Explica por que a falta não pôde ser marcada. */
    private static String motivoDaRecusa(Senha senha) {
        if (senha.getStatus() != StatusSenha.CHAMADA) {
            return MENSAGEM_SO_CHAMADA;
        }
        int chamadas = senha.getQuantidadeChamadas();
        return "A senha " + String.format("%03d", senha.getNumero()) + " foi chamada " + chamadas
            + (chamadas == 1 ? " vez" : " vezes") + ". A falta só pode ser marcada depois de "
            + SenhaRepository.CHAMADAS_PARA_FALTA + " chamadas";
    }
}
