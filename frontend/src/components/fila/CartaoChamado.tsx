import type { PosicaoNaFila } from '../../services/fila'

// As classes fila-* estão em pages/EscolhaServico.css, importado pela tela da fila.

/** Aviso na tela do paciente chamado, com o serviço e o número (US13 - SCRUM-165). */
export default function CartaoChamado({ senha }: { senha: PosicaoNaFila }) {
  const idTitulo = 'senha-' + senha.id
  let titulo = 'Você foi chamado'
  let orientacao = 'Dirija-se ao atendimento agora.'
  if (senha.status === 'EM_ATENDIMENTO') {
    titulo = 'Em atendimento'
    orientacao = 'O seu atendimento já começou.'
  }
  return (
    <section className="fila-cartao fila-chamado" aria-labelledby={idTitulo} role="status">
      <h2 id={idTitulo}>{titulo}</h2>
      <p className="fila-chamado-servico">{senha.servico}</p>
      <p className="fila-chamado-rotulo">Senha</p>
      <p className="fila-chamado-numero">{senha.numero}</p>
      <p className="fila-chamado-orientacao">{orientacao}</p>
    </section>
  )
}

