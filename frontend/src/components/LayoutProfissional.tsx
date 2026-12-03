import type { ReactNode } from 'react'
import LayoutComMenu from './LayoutComMenu'

type Props = {
  children: ReactNode
}

/** Ícone de megafone, para a chamada. */
function IconeChamada() {
  return (
    <svg className="recepcao-menu-icone" viewBox="0 0 24 24" aria-hidden="true">
      <path d="M3 10v4h4l8 5V5l-8 5H3z" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinejoin="round" />
      <path d="M18.5 9a4 4 0 010 6" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" />
    </svg>
  )
}

/** Moldura da tela do profissional de saúde: barra lateral no computador e no topo no celular. */
export default function LayoutProfissional({ children }: Props) {
  return (
    <LayoutComMenu
      rotuloDoMenu="Menu do profissional"
      inicial="P"
      nomeDoUsuario="Profissional"
      itens={[
        { para: '/profissional', texto: 'Atendimento', icone: <IconeChamada />, exato: true },
      ]}
    >
      {children}
    </LayoutComMenu>
  )
}
