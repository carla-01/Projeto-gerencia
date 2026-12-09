import { podeCancelar } from '../../services/fila'
import type { PosicaoNaFila } from '../../services/fila'

// As classes fila-* estão em pages/EscolhaServico.css, importado pela tela da fila.

/** "2026-11-10" vira "10/11/2026" (a data já vem no dia local da UBS). */
function formatarData(data: string): string {
  const [ano, mes, dia] = data.split('-')
  return dia + '/' + mes + '/' + ano
}

/** Quantas pessoas faltam, do jeito que o paciente lê. */
function textoPessoasAFrente(pessoas: number): string {
  if (pessoas === 0) {
    return 'Você é o próximo da fila'
  }
  if (pessoas === 1) {
    return '1 pessoa na sua frente'
  }
  return pessoas + ' pessoas na sua frente'
}

/** Estimativa de espera (US16). Sem histórico no dia, avisa que não dá para estimar. */
function textoEstimativa(minutos: number | null | undefined): string {
  if (minutos === null || minutos === undefined) {
    return 'Estimativa indisponível no momento'
  }
  if (minutos < 1) {
    return 'Estimativa: menos de 1 min'
  }
  return 'Estimativa: cerca de ' + minutos + ' min'
}

type PropsCartaoSenha = {
  senha: PosicaoNaFila
  /** true quando o paciente clicou em "Cancelar senha" e falta confirmar. */
  confirmando: boolean
  cancelando: boolean
  onPedirCancelamento: () => void
  onConfirmarCancelamento: () => void
  onDesistir: () => void
}

/** Senha do paciente com a posição (US07) e o botão de cancelar com confirmação (US08). */
export default function CartaoSenha({
  senha,
  confirmando,
  cancelando,
  onPedirCancelamento,
  onConfirmarCancelamento,
  onDesistir,
}: PropsCartaoSenha) {
  const idTitulo = 'senha-' + senha.id
  let orientacao = 'Faça o check-in na recepção quando chegar à UBS.'
  if (senha.status === 'PRESENTE') {
    orientacao = 'Check-in feito. Aguarde ser chamado.'
  }
  let textoConfirmar = 'Sim, cancelar'
  if (cancelando) {
    textoConfirmar = 'Cancelando...'
  }
  return (
    <section className="fila-cartao fila-senha" aria-labelledby={idTitulo}>
      <h2 id={idTitulo}>Sua senha</h2>
      <p className="fila-senha-servico">{senha.servico}</p>
      <div className="fila-senha-dados">
        <div>
          <p className="fila-senha-rotulo">Senha</p>
          <p className="fila-senha-numero">{senha.numero}</p>
        </div>
        <div>
          <p className="fila-senha-rotulo">Posição</p>
          <p className="fila-senha-numero">{senha.posicao}º</p>
        </div>
      </div>
      <p className="fila-senha-frente">{textoPessoasAFrente(senha.pessoasAFrente)}</p>
      <p className="fila-senha-estimativa">{textoEstimativa(senha.estimativaMinutos)}</p>
      <p className="fila-detalhe">
        Senha de {formatarData(senha.data)}. {orientacao}
      </p>

      {podeCancelar(senha.status) && (
        <div className="fila-cancelar">
          {!confirmando && (
            <button
              type="button"
              className="fila-botao-cancelar"
              aria-label={'Cancelar a senha de ' + senha.servico}
              onClick={onPedirCancelamento}
            >
              Cancelar senha
            </button>
          )}
          {confirmando && (
            <>
              <p className="fila-confirmacao">Tem certeza? Você vai sair da fila de {senha.servico}.</p>
              <div className="fila-confirmacao-botoes">
                <button
                  type="button"
                  className="fila-botao-cancelar fila-botao-confirmar-cancelamento"
                  disabled={cancelando}
                  onClick={onConfirmarCancelamento}
                >
                  {textoConfirmar}
                </button>
                <button type="button" className="fila-botao-secundario" disabled={cancelando} onClick={onDesistir}>
                  Não, manter a senha
                </button>
              </div>
            </>
          )}
        </div>
      )}
    </section>
  )
}

