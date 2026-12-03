import type { ReactNode } from 'react'
import { NavLink, useNavigate } from 'react-router-dom'
import { fazerLogout } from '../services/auth'
import { IconeCruz } from './Icones'
// Moldura dos protótipos R2 e R3: barra lateral azul no computador, topo no celular.
import './LayoutRecepcao.css'

export type ItemDoMenu = {
  para: string
  texto: string
  icone: ReactNode
  /** true quando o item só fica destacado no endereço exato (ex.: /recepcao, e não /recepcao/cadastrar). */
  exato?: boolean
}

type Props = {
  /** Nome do menu para leitores de tela, ex.: "Menu da recepção". */
  rotuloDoMenu: string
  itens: ItemDoMenu[]
  /** Letra no círculo do usuário. */
  inicial: string
  nomeDoUsuario: string
  children: ReactNode
}

// O item do menu da página aberta fica destacado.
function classeItem({ isActive }: { isActive: boolean }) {
  if (isActive) {
    return 'recepcao-menu-item recepcao-menu-item-ativo'
  }
  return 'recepcao-menu-item'
}

/**
 * Moldura comum às telas da recepção, do profissional e do gestor (SCRUM-185): logo, menu,
 * usuário com o botão "Sair" e o conteúdo da página.
 */
export default function LayoutComMenu({ rotuloDoMenu, itens, inicial, nomeDoUsuario, children }: Props) {
  const navigate = useNavigate()

  function sair() {
    fazerLogout()
    navigate('/login', { replace: true })
  }

  return (
    <div className="recepcao-pagina">
      <aside className="recepcao-lateral">
        <div className="recepcao-logo">
          <span className="recepcao-logo-selo">
            <IconeCruz className="recepcao-logo-icone" />
          </span>
          <div>
            <strong>FilaSUS</strong>
            <span>Unidade Básica de Saúde</span>
          </div>
        </div>

        <nav className="recepcao-menu" aria-label={rotuloDoMenu}>
          {itens.map((item) => (
            <NavLink key={item.para} to={item.para} end={item.exato} className={classeItem}>
              {item.icone}
              <span>{item.texto}</span>
            </NavLink>
          ))}
        </nav>

        <div className="recepcao-usuario">
          <span className="recepcao-avatar" aria-hidden="true">{inicial}</span>
          <div className="recepcao-usuario-texto">
            <strong>{nomeDoUsuario}</strong>
            <button type="button" className="recepcao-sair" onClick={sair}>
              Sair
            </button>
          </div>
        </div>
      </aside>

      <div className="recepcao-conteudo">{children}</div>
    </div>
  )
}
