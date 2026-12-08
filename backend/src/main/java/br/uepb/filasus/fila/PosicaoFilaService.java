package br.uepb.filasus.fila;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import br.uepb.filasus.atendimento.TempoMedioAtendimentoService;
import br.uepb.filasus.paciente.Paciente;
import br.uepb.filasus.paciente.PacienteRepository;

/**
 * Posição do paciente na fila (US-07 - SCRUM-139).
 *
 * Na frente ficam as senhas do mesmo serviço e do mesmo dia que ainda estão na fila
 * (AGUARDANDO ou PRESENTE) e vêm antes na ordem de atendimento (OrdemFila): a prioridade
 * legal passa na frente e, no mesmo nível, vale o número da senha (US-11 - SCRUM-159).
 * Senha chamada, em atendimento, atendida, cancelada ou faltosa não conta.
 * A senha chamada ou em atendimento continua aparecendo para o dono, sem posição
 * (posição 0), para ele ver que foi chamado (US-13 - SCRUM-163).
 *
 * Quem está na fila recebe também a estimativa de espera (US-16 - SCRUM-189): pessoas na
 * frente vezes o tempo médio de atendimento do serviço, em minutos arredondados para cima.
 * Como o canal em tempo real usa esta mesma resposta, a estimativa vai também no evento SSE.
 */
@Service
public class PosicaoFilaService {

    private final PacienteRepository pacienteRepository;
    private final SenhaRepository senhaRepository;
    private final Clock clock;
    private final TempoMedioAtendimentoService tempoMedioService;

    public PosicaoFilaService(PacienteRepository pacienteRepository, SenhaRepository senhaRepository,
                              Clock clock, TempoMedioAtendimentoService tempoMedioService) {
        this.pacienteRepository = pacienteRepository;
        this.senhaRepository = senhaRepository;
        this.clock = clock;
        this.tempoMedioService = tempoMedioService;
    }

    /**
     * Senhas ativas de hoje do paciente logado (usuarioId vem do token), com a posição de cada uma.
     * Lista vazia quando ele não está em nenhuma fila.
     */
    @Transactional(readOnly = true)
    public List<PosicaoFilaResponse> minhasSenhas(Long usuarioId) {
        Paciente paciente = pacienteRepository.findByUsuario_Id(usuarioId)
            .orElseThrow(PacienteNaoEncontradoException::new);

        // Dia local da UBS: o Clock do projeto está no fuso da unidade (RelogioConfig).
        LocalDate hoje = LocalDate.now(clock);
        return senhaRepository.buscarSenhasAtivas(paciente, hoje).stream()
            .map(senha -> montarResposta(senha, hoje))
            .toList();
    }

    /**
     * Posição de uma senha para o canal em tempo real (US-17 - SCRUM-192). Só o dono acompanha:
     * a senha de outro paciente dá SenhaDeOutroPacienteException (403).
     */
    @Transactional(readOnly = true)
    public PosicaoFilaResponse posicaoParaODono(Long usuarioId, Long senhaId) {
        Paciente paciente = pacienteRepository.findByUsuario_Id(usuarioId)
            .orElseThrow(PacienteNaoEncontradoException::new);
        Senha senha = senhaRepository.findById(senhaId)
            .orElseThrow(SenhaNaoEncontradaException::new);
        if (!senha.getPaciente().getId().equals(paciente.getId())) {
            throw new SenhaDeOutroPacienteException();
        }
        return montarResposta(senha, senha.getDataRef());
    }

    /**
     * Posição de várias senhas do mesmo serviço de uma vez (US-17 - SCRUM-192). A fila do dia é
     * lida uma vez só, para não repetir a consulta para cada paciente conectado.
     *
     * Roda numa transação nova porque é chamada depois que a transação da mudança já foi gravada.
     */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Map<Long, PosicaoFilaResponse> posicoes(Collection<Long> senhaIds) {
        Map<Long, PosicaoFilaResponse> respostas = new HashMap<>();
        Map<String, List<Senha>> filas = new HashMap<>();
        Map<Long, Optional<Duration>> temposMedios = new HashMap<>();
        for (Senha senha : senhaRepository.findAllById(senhaIds)) {
            if (!SenhaRepository.STATUS_NA_FILA.contains(senha.getStatus())) {
                respostas.put(senha.getId(), PosicaoFilaResponse.foraDaFila(senha));
                continue;
            }
            String chave = senha.getServico().getId() + "|" + senha.getDataRef();
            List<Senha> fila = filas.computeIfAbsent(chave,
                c -> senhaRepository.filaDoDia(senha.getServico(), senha.getDataRef()));
            Optional<Duration> tempoMedio = temposMedios.computeIfAbsent(senha.getServico().getId(),
                tempoMedioService::tempoMedio);
            respostas.put(senha.getId(), comEstimativa(senha, indiceNaFila(fila, senha), tempoMedio));
        }
        return respostas;
    }

    private int indiceNaFila(List<Senha> fila, Senha minha) {
        int aFrente = 0;
        for (Senha senha : fila) {
            if (senha.getId().equals(minha.getId())) {
                break;
            }
            aFrente = aFrente + 1;
        }
        return aFrente;
    }

    private PosicaoFilaResponse montarResposta(Senha senha, LocalDate hoje) {
        if (!SenhaRepository.STATUS_NA_FILA.contains(senha.getStatus())) {
            return PosicaoFilaResponse.foraDaFila(senha);
        }
        return comEstimativa(senha, pessoasAFrente(senha, hoje),
            tempoMedioService.tempoMedio(senha.getServico().getId()));
    }

    /** Sem tempo médio (sem histórico hoje), a estimativa vai nula: não se inventa número. */
    private PosicaoFilaResponse comEstimativa(Senha senha, int aFrente, Optional<Duration> tempoMedio) {
        Integer minutos = null;
        if (tempoMedio.isPresent()) {
            long segundos = tempoMedio.get().multipliedBy(aFrente).toSeconds();
            minutos = (int) Math.ceil(segundos / 60.0);
        }
        return new PosicaoFilaResponse(senha, aFrente, minutos);
    }

    /** Quantas senhas vêm antes desta na fila do serviço, já com a prioridade legal. */
    private int pessoasAFrente(Senha minha, LocalDate hoje) {
        return indiceNaFila(senhaRepository.filaDoDia(minha.getServico(), hoje), minha);
    }
}
