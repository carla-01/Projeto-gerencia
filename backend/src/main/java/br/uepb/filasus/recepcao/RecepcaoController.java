package br.uepb.filasus.recepcao;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.uepb.filasus.fila.Senha;
import br.uepb.filasus.fila.SenhaRepository;
import br.uepb.filasus.fila.Servico;
import br.uepb.filasus.fila.ServicoRepository;
import br.uepb.filasus.fila.StatusSenha;
import br.uepb.filasus.paciente.Prioridade;

@RestController
@RequestMapping("/api/recepcao")
public class RecepcaoController {

    private final ServicoRepository servicoRepository;
    private final SenhaRepository senhaRepository;
    private final Clock clock;

    public RecepcaoController(ServicoRepository servicoRepository, SenhaRepository senhaRepository, Clock clock) {
        this.servicoRepository = servicoRepository;
        this.senhaRepository = senhaRepository;
        this.clock = clock;
    }

    /**
     * Fila do dia no painel da recepção (US02 - SCRUM-38, bug SCRUM-177): as senhas de hoje que ainda
     * esperam ser chamadas, por serviço em ordem alfabética e, dentro dele, na ordem de atendimento.
     * O CPF não vai na resposta: a tela só precisa do número e do nome.
     *
     * Desde a US12 (SCRUM-216) a lista também traz, no começo de cada serviço, as senhas chamadas
     * que o paciente ainda não atendeu, com quantas vezes foram chamadas: com 3 chamadas a recepção
     * registra a falta.
     */
    @GetMapping("/fila")
    @Transactional(readOnly = true)
    public ResponseEntity<FilaRecepcaoResponse> filaDoDia(Authentication autenticacao) {
        LocalDate hoje = LocalDate.now(clock);
        List<ItemFila> fila = new ArrayList<>();
        for (Servico servico : servicoRepository.findAll(Sort.by("nome"))) {
            List<Senha> chamadas = senhaRepository.findByServicoAndDataRefAndStatusIn(
                servico, hoje, List.of(StatusSenha.CHAMADA)).stream()
                .sorted(Comparator.comparing(Senha::getChamadaEm, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(Senha::getNumero))
                .toList();
            for (Senha senha : chamadas) {
                fila.add(new ItemFila(senha));
            }
            for (Senha senha : senhaRepository.filaDoDia(servico, hoje)) {
                fila.add(new ItemFila(senha));
            }
        }
        return ResponseEntity.ok(new FilaRecepcaoResponse(autenticacao.getName(), fila));
    }

    public record FilaRecepcaoResponse(String usuarioId, List<ItemFila> fila) {
    }

    /** quantidadeChamadas: 0 para quem ainda espera; de 1 a 3 para quem foi chamado (US12). */
    public record ItemFila(Long senhaId, int numero, String servico, String nomePaciente, StatusSenha status,
                           Prioridade prioridade, int quantidadeChamadas) {

        ItemFila(Senha senha) {
            this(senha.getId(), senha.getNumero(), senha.getServico().getNome(), senha.getPaciente().getNome(),
                senha.getStatus(), senha.getPrioridadeAplicada(), senha.getQuantidadeChamadas());
        }
    }
}
