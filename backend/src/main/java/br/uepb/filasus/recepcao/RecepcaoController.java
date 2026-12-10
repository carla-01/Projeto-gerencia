package br.uepb.filasus.recepcao;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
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
     */
    @GetMapping("/fila")
    @Transactional(readOnly = true)
    public ResponseEntity<FilaRecepcaoResponse> filaDoDia(Authentication autenticacao) {
        LocalDate hoje = LocalDate.now(clock);
        List<ItemFila> fila = new ArrayList<>();
        for (Servico servico : servicoRepository.findAll(Sort.by("nome"))) {
            for (Senha senha : senhaRepository.filaDoDia(servico, hoje)) {
                fila.add(new ItemFila(senha.getId(), senha.getNumero(), servico.getNome(),
                    senha.getPaciente().getNome(), senha.getStatus(), senha.getPrioridadeAplicada()));
            }
        }
        return ResponseEntity.ok(new FilaRecepcaoResponse(autenticacao.getName(), fila));
    }

    public record FilaRecepcaoResponse(String usuarioId, List<ItemFila> fila) {
    }

    public record ItemFila(Long senhaId, int numero, String servico, String nomePaciente, StatusSenha status,
                           Prioridade prioridade) {
    }
}
