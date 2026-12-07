package br.uepb.filasus.fila;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Canal em tempo real da fila (US-17 - SCRUM-192, driver DA-DES-I1-01).
 *
 * Cada paciente abre um canal SSE para a própria senha. Os canais ficam agrupados por serviço:
 * quando a fila de um serviço muda (FilaAlteradaEvent), todos os pacientes conectados a esse
 * serviço recebem o evento "posicao" com a posição nova. Quando a senha sai da fila de vez
 * (atendida, cancelada ou faltosa), o último evento é enviado e o canal é fechado.
 *
 * Os canais ficam na memória do back-end. Se ele reiniciar, o front reconecta (SCRUM-194).
 */
@Service
public class FilaTempoRealService {

    static final String EVENTO_POSICAO = "posicao";

    /** Tempo máximo de um canal aberto; depois disso o front reconecta sozinho. */
    static final long TEMPO_MAXIMO_MS = 30 * 60 * 1000L;

    /** Intervalo do heartbeat, que mantém a conexão viva e revela canais que caíram. */
    static final long HEARTBEAT_MS = 20_000L;

    private static final Set<StatusSenha> STATUS_FINAIS =
        Set.of(StatusSenha.ATENDIDA, StatusSenha.CANCELADA, StatusSenha.FALTOSO);

    private static final Logger LOG = LoggerFactory.getLogger(FilaTempoRealService.class);

    /** Canais abertos por serviço. */
    private final Map<Long, Set<Canal>> canaisPorServico = new ConcurrentHashMap<>();

    private final PosicaoFilaService posicaoFilaService;
    private final SenhaRepository senhaRepository;

    public FilaTempoRealService(PosicaoFilaService posicaoFilaService, SenhaRepository senhaRepository) {
        this.posicaoFilaService = posicaoFilaService;
        this.senhaRepository = senhaRepository;
    }

    /** Um paciente conectado, acompanhando uma senha. */
    private record Canal(Long servicoId, Long senhaId, SseEmitter emitter) {
    }

    /**
     * Abre o canal da senha do paciente logado e já manda a posição atual. Só o dono abre:
     * a senha de outro paciente dá SenhaDeOutroPacienteException (403).
     */
    public SseEmitter abrir(Long usuarioId, Long senhaId) {
        PosicaoFilaResponse atual = posicaoFilaService.posicaoParaODono(usuarioId, senhaId);
        SseEmitter emitter = new SseEmitter(TEMPO_MAXIMO_MS);
        if (STATUS_FINAIS.contains(atual.status())) {
            enviarEFechar(emitter, atual);
            return emitter;
        }

        Long servicoId = servicoDaSenha(senhaId);
        Canal canal = new Canal(servicoId, senhaId, emitter);
        canaisPorServico.computeIfAbsent(servicoId, id -> ConcurrentHashMap.newKeySet()).add(canal);
        emitter.onCompletion(() -> remover(canal));
        emitter.onTimeout(() -> remover(canal));
        emitter.onError(erro -> remover(canal));

        if (!enviar(canal, atual)) {
            remover(canal);
        }
        return emitter;
    }

    /**
     * Manda a posição nova para quem está conectado ao serviço. Roda depois que a transação da
     * mudança é gravada, para o paciente nunca receber uma posição que ainda pode ser desfeita.
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void aoAlterarFila(FilaAlteradaEvent evento) {
        Set<Canal> canais = canaisPorServico.get(evento.servicoId());
        if (canais == null || canais.isEmpty()) {
            return;
        }
        List<Canal> conectados = List.copyOf(canais);
        Map<Long, PosicaoFilaResponse> posicoes =
            posicaoFilaService.posicoes(conectados.stream().map(Canal::senhaId).toList());

        for (Canal canal : conectados) {
            PosicaoFilaResponse posicao = posicoes.get(canal.senhaId());
            if (posicao == null) {
                // A senha foi apagada: não há mais o que acompanhar.
                remover(canal);
                canal.emitter().complete();
            } else if (STATUS_FINAIS.contains(posicao.status())) {
                remover(canal);
                enviarEFechar(canal.emitter(), posicao);
            } else if (!enviar(canal, posicao)) {
                remover(canal);
            }
        }
    }

    /** Comentário SSE periódico: mantém a conexão aberta e tira da lista os canais que caíram. */
    @Scheduled(fixedRate = HEARTBEAT_MS, initialDelay = HEARTBEAT_MS)
    public void enviarHeartbeat() {
        for (Set<Canal> canais : canaisPorServico.values()) {
            for (Canal canal : List.copyOf(canais)) {
                try {
                    canal.emitter().send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException conexaoCaiu) {
                    remover(canal);
                }
            }
        }
    }

    /** Quantos pacientes estão conectados ao serviço; usado nos testes e na verificação do driver. */
    public int conexoesAbertas(Long servicoId) {
        Set<Canal> canais = canaisPorServico.get(servicoId);
        return canais == null ? 0 : canais.size();
    }

    private Long servicoDaSenha(Long senhaId) {
        return senhaRepository.buscarServicoId(senhaId)
            .orElseThrow(SenhaNaoEncontradaException::new);
    }

    private boolean enviar(Canal canal, PosicaoFilaResponse posicao) {
        try {
            canal.emitter().send(eventoPosicao(posicao));
            return true;
        } catch (IOException | IllegalStateException conexaoCaiu) {
            // O paciente fechou a tela ou a rede caiu; o front reconecta quando voltar.
            LOG.debug("Canal da senha {} fechado: {}", canal.senhaId(), conexaoCaiu.getMessage());
            return false;
        }
    }

    private void enviarEFechar(SseEmitter emitter, PosicaoFilaResponse posicao) {
        try {
            emitter.send(eventoPosicao(posicao));
            emitter.complete();
        } catch (IOException | IllegalStateException conexaoCaiu) {
            emitter.completeWithError(conexaoCaiu);
        }
    }

    private static SseEmitter.SseEventBuilder eventoPosicao(PosicaoFilaResponse posicao) {
        return SseEmitter.event().name(EVENTO_POSICAO).data(posicao, MediaType.APPLICATION_JSON);
    }

    private void remover(Canal canal) {
        Set<Canal> canais = canaisPorServico.get(canal.servicoId());
        if (canais != null) {
            canais.remove(canal);
        }
    }
}
