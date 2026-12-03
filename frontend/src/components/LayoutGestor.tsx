import type { ReactNode } from 'react'
import LayoutComMenu from './LayoutComMenu'

type Props = {
  children: ReactNode
}

/** Ícone de grupo de pessoas, para os funcionários. */
function IconeFuncionarios() {
  return (
    <svg className="recepcao-menu-icone" viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="9" cy="8" r="3.5" fill="none" stroke="currentColor" strokeWidth="1.9" />
      <path d="M2.5 20c0-3.6 2.9-5.5 6.5-5.5s6.5 1.9 6.5 5.5" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" />
      <path d="M16 4.8a3.5 3.5 0 0 1 0 6.4M18.5 14.8c1.9.7 3 2.4 3 5.2" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" />
    </svg>
  )
}

/** Ícone de relógio, para os horários das filas. */
function IconeFilas() {
  return (
    <svg className="recepcao-menu-icone" viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="12" cy="12" r="8.5" fill="none" stroke="currentColor" strokeWidth="1.9" />
      <path d="M12 7.5V12l3 2" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" />
    </svg>
  )
}

/** Moldura das telas do gestor (US03 - SCRUM-152), com o menu do gestor. */
export default function LayoutGestor({ children }: Props) {
  return (
    <LayoutComMenu
      rotuloDoMenu="Menu do gestor"
      inicial="G"
      nomeDoUsuario="Gestão"
      itens={[
        { para: '/gestor', texto: 'Funcionários', icone: <IconeFuncionarios />, exato: true },
        { para: '/gestor/configurar-filas', texto: 'Configurar filas', icone: <IconeFilas /> },
      ]}
    >
      {children}
    </LayoutComMenu>
  )
}
