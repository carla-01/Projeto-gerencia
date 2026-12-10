/**
 * Ícones repetidos entre as telas (SCRUM-185). Cada tela passa a própria classe, então a
 * aparência continua a mesma de antes.
 */

import type { ReactNode } from 'react'

type Props = {
  className?: string
}

/** Cruz da saúde usada como logo do FilaSUS. */
export function IconeCruz({ className }: Props) {
  return (
    <svg className={className} viewBox="0 0 24 24" aria-hidden="true">
      <path d="M9 2h6v7h7v6h-7v7H9v-7H2V9h7z" fill="currentColor" />
    </svg>
  )
}

/** Círculo com "!", nas caixas de erro. */
export function IconeAlerta({ className }: Props) {
  return (
    <svg className={className} viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" strokeWidth="1.8" />
      <path d="M12 7.5v5.5" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
      <circle cx="12" cy="16.5" r="1.2" fill="currentColor" />
    </svg>
  )
}

/** Ícones de traço usados na área do paciente (fila, serviços e botões). */
function Traco({ className, children }: Props & { children: ReactNode }) {
  return (
    <svg
      className={className}
      viewBox="0 0 24 24"
      aria-hidden="true"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      {children}
    </svg>
  )
}

/** Uma pessoa, para quem está na frente na fila. */
export function IconePessoa({ className }: Props) {
  return (
    <Traco className={className}>
      <circle cx="12" cy="8" r="4" />
      <path d="M4 21v-1a6 6 0 0 1 6-6h4a6 6 0 0 1 6 6v1" />
    </Traco>
  )
}

/** Pessoa com visto, para o próprio paciente na fila. */
export function IconePessoaCheck({ className }: Props) {
  return (
    <Traco className={className}>
      <circle cx="9" cy="7" r="4" />
      <path d="M2 21v-2a4 4 0 0 1 4-4h6a4 4 0 0 1 4 4v2" />
      <path d="m16 11 2 2 4-4" />
    </Traco>
  )
}

/** Seta circular, no botão de atualizar. */
export function IconeAtualizar({ className }: Props) {
  return (
    <Traco className={className}>
      <path d="M21 12a9 9 0 1 1-3-6.7L21 8" />
      <path d="M21 3v5h-5" />
    </Traco>
  )
}

/** Porta com seta, no botão de sair. */
export function IconeSair({ className }: Props) {
  return (
    <Traco className={className}>
      <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
      <path d="m16 17 5-5-5-5" />
      <path d="M21 12H9" />
    </Traco>
  )
}

/** Estetoscópio, no serviço de clínica geral. */
export function IconeEstetoscopio({ className }: Props) {
  return (
    <Traco className={className}>
      <path d="M11 2v2" />
      <path d="M5 2v2" />
      <path d="M5 3H4a2 2 0 0 0-2 2v4a6 6 0 0 0 12 0V5a2 2 0 0 0-2-2h-1" />
      <path d="M8 15a6 6 0 0 0 12 0v-3" />
      <circle cx="20" cy="10" r="2" />
    </Traco>
  )
}

/** Visto, nos avisos de sucesso. */
export function IconeCheck({ className }: Props) {
  return (
    <svg className={className} viewBox="0 0 24 24" aria-hidden="true">
      <path d="M5 12.5l4.5 4.5L19 7.5" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}
