import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import CheckIn from '../components/CheckIn'
import { ErroApi } from '../services/api'
import { fazerLogout } from '../services/auth'
import { buscarFilaDoDia } from '../services/recepcao'
import './PainelRecepcao.css'

export default function PainelRecepcao() {
  const navigate = useNavigate()
  const [fila, setFila] = useState<unknown[]>([])
  const [carregando, setCarregando] = useState(true)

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
  }, [navigate])

  if (carregando) {
    return <main className="painel-recepcao"><p>Carregando fila do dia...</p></main>
  }

  return (
    <main className="painel-recepcao">
      <header className="painel-recepcao-cabecalho">
        <p>Recepção</p>
        <h1>Painel da recepção</h1>
      </header>

      <CheckIn />

      <section className="painel-recepcao-fila">
        <h2>Fila do dia</h2>
        {fila.length === 0 ? (
          <p>Nenhuma pessoa na fila.</p>
        ) : (
          <ul>{fila.map((item, indice) => <li key={indice}>{String(item)}</li>)}</ul>
        )}
      </section>
    </main>
  )
}
