import type { ReactNode } from 'react'
import LayoutComMenu from './LayoutComMenu'

type Props = {
  children: ReactNode
}

/** Ícone de lista, para a fila do dia. */
function IconeFila() {
  return (
    <svg className="recepcao-menu-icone" viewBox="0 0 24 24" aria-hidden="true">
      <path d="M8 6h12M8 12h12M8 18h12" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
      <circle cx="4" cy="6" r="1.3" fill="currentColor" />
      <circle cx="4" cy="12" r="1.3" fill="currentColor" />
      <circle cx="4" cy="18" r="1.3" fill="currentColor" />
    </svg>
  )
}

/** Ícone de pessoa com "+", para o cadastro. */
function IconeCadastrar() {
  return (
    <svg className="recepcao-menu-icone" viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="9" cy="8" r="3.5" fill="none" stroke="currentColor" strokeWidth="1.9" />
      <path d="M2.5 20c0-3.6 2.9-5.5 6.5-5.5s6.5 1.9 6.5 5.5" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" />
      <path d="M19 8v6M16 11h6" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" />
    </svg>
  )
}

/**
 * Moldura das telas da recepção, conforme os protótipos R2 e R3:
 * barra lateral azul com o menu no computador; no celular, barra no topo.
 */
export default function LayoutRecepcao({ children }: Props) {
  return (
    <LayoutComMenu
      rotuloDoMenu="Menu da recepção"
      inicial="R"
      nomeDoUsuario="Recepção"
      itens={[
        { para: '/recepcao', texto: 'Fila do dia', icone: <IconeFila />, exato: true },
        { para: '/recepcao/cadastrar', texto: 'Cadastrar paciente', icone: <IconeCadastrar /> },
      ]}
    >
      {children}
    </LayoutComMenu>
  )
}
