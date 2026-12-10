import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import CheckIn from '../components/CheckIn'
import { ErroApi } from '../services/api'
import { fazerLogout } from '../services/auth'
import { formatarNumero, textoPrioridade } from '../services/formatos'
import { buscarFilaDoDia } from '../services/recepcao'
import type { ItemFila } from '../services/recepcao'
import './PainelRecepcao.css'

export default function PainelRecepcao() {
  const navigate = useNavigate()
  const [fila, setFila] = useState<ItemFila[]>([])
  const [carregando, setCarregando] = useState(true)
  // Sobe a cada mudança feita no check-in, para buscar a fila de novo (SCRUM-177).
  const [versaoDaFila, setVersaoDaFila] = useState(0)

  useEffect(() => {
    const controller = new AbortController()

    buscarFilaDoDia(controller.signal)
      .then((lista) => {
        setFila(lista)
        setCarregando(false)
      })
      .catch((e) => {
        if (e instanceof ErroApi && e.tipo === 'sem-permissao') {
          navigate('/acesso-negado', { replace: true })
          return
        }
        if (e instanceof ErroApi && e.tipo === 'sem-login') {
          fazerLogout()
          navigate('/login', { replace: true })
          return
        }
        setCarregando(false)
      })
    return () => controller.abort()
  }, [navigate, versaoDaFila])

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
                  <span>{item.status === 'PRESENTE' ? 'Presente' : 'Aguardando'}</span>
                  {item.prioridade !== 'NENHUMA' && (
                    <span className="painel-recepcao-prioridade">{textoPrioridade(item.prioridade)}</span>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>
    </main>
  )
}
