import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import CheckIn from '../components/CheckIn'
import { ErroApi } from '../services/api'
import { fazerLogout } from '../services/auth'
import { formatarNumero, textoPrioridade } from '../services/formatos'
import { ErroFalta, MENSAGEM_FALTA_PADRAO, buscarFilaDoDia, podeRegistrarFalta, registrarFalta } from '../services/recepcao'
import type { ItemFila } from '../services/recepcao'
import './PainelRecepcao.css'

function textoSituacao(item: ItemFila): string {
  if (item.status === 'CHAMADA') {
    return 'Chamado ' + item.quantidadeChamadas + 'x'
  }
  return item.status === 'PRESENTE' ? 'Presente' : 'Aguardando'
}

export default function PainelRecepcao() {
  const navigate = useNavigate()
  const [fila, setFila] = useState<ItemFila[]>([])
  const [carregando, setCarregando] = useState(true)
  // Sobe a cada mudança feita no check-in ou na falta, para buscar a fila de novo (SCRUM-177).
  const [versaoDaFila, setVersaoDaFila] = useState(0)
  // Senha com a falta sendo registrada, para não mandar dois cliques (US12).
  const [registrandoFalta, setRegistrandoFalta] = useState<number | null>(null)
  const [avisoFalta, setAvisoFalta] = useState('')

  /** Sessão expirada ou perfil errado: sai da tela. Devolve true quando tratou o erro. */
  const tratarErroDeSessao = useCallback((e: unknown): boolean => {
    if (e instanceof ErroApi && e.tipo === 'sem-permissao') {
      navigate('/acesso-negado', { replace: true })
      return true
    }
    if (e instanceof ErroApi && e.tipo === 'sem-login') {
      fazerLogout()
      navigate('/login', { replace: true })
      return true
    }
    return false
  }, [navigate])

  useEffect(() => {
    const controller = new AbortController()

    buscarFilaDoDia(controller.signal)
      .then((lista) => {
        setFila(lista)
        setCarregando(false)
      })
      .catch((e) => {
        if (tratarErroDeSessao(e)) {
          return
        }
        setCarregando(false)
      })
    return () => controller.abort()
  }, [tratarErroDeSessao, versaoDaFila])

  async function aoRegistrarFalta(item: ItemFila) {
    setAvisoFalta('')
    setRegistrandoFalta(item.senhaId)
    try {
      await registrarFalta(item.senhaId)
      // A senha faltosa sai da fila do dia (US12).
      setVersaoDaFila((versao) => versao + 1)
    } catch (e) {
      if (tratarErroDeSessao(e)) {
        return
      }
      setAvisoFalta(e instanceof ErroFalta || e instanceof ErroApi ? e.message : MENSAGEM_FALTA_PADRAO)
    } finally {
      setRegistrandoFalta(null)
    }
  }

  if (carregando) {
    return <main className="painel-recepcao"><p>Carregando fila do dia...</p></main>
  }

  return (
    <main className="painel-recepcao">
      <header className="painel-recepcao-cabecalho">
        <p>Recepção</p>
        <h1>Painel da recepção</h1>
      </header>

      <CheckIn aoAlterarFila={() => setVersaoDaFila((versao) => versao + 1)} />

      <section className="painel-recepcao-fila">
        <h2>Fila do dia</h2>
        {avisoFalta !== '' && (
          <p className="painel-recepcao-aviso" role="alert">{avisoFalta}</p>
        )}
        {fila.length === 0 ? (
          <p>Nenhuma pessoa na fila.</p>
        ) : (
          <ul className="painel-recepcao-lista">
            {fila.map((item) => (
              <li key={item.senhaId}>
                <strong className="painel-recepcao-numero">{formatarNumero(item.numero)}</strong>
                <div>
                  <p className="painel-recepcao-nome">{item.nomePaciente}</p>
                  <p>{item.servico}</p>
                </div>
                <div className="painel-recepcao-selos">
                  <span className={item.status === 'CHAMADA' ? 'painel-recepcao-chamado' : undefined}>
                    {textoSituacao(item)}
                  </span>
                  {item.prioridade !== 'NENHUMA' && (
                    <span className="painel-recepcao-prioridade">{textoPrioridade(item.prioridade)}</span>
                  )}
                </div>
                <button
                  type="button"
                  className="painel-recepcao-falta"
                  disabled={!podeRegistrarFalta(item) || registrandoFalta !== null}
                  title={podeRegistrarFalta(item) ? undefined : 'Disponível depois da 3ª chamada'}
                  aria-label={'Registrar falta da senha ' + formatarNumero(item.numero)}
                  onClick={() => aoRegistrarFalta(item)}
                >
                  {registrandoFalta === item.senhaId ? 'Registrando...' : 'Registrar falta'}
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
    </main>
  )
}
