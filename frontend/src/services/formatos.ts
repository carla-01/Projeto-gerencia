/** Formatos usados nas telas da recepção. */
import type { PrioridadeSenha } from './checkIn'

/** 7 vira "007", como no painel de senhas. */
export function formatarNumero(numero: number): string {
  return String(numero).padStart(3, '0')
}

export function textoPrioridade(prioridade: PrioridadeSenha): string {
  if (prioridade === 'IDOSO') {
    return 'Idoso 60+'
  }
  if (prioridade === 'GESTANTE') {
    return 'Gestante'
  }
  if (prioridade === 'PCD') {
    return 'Pessoa com deficiência'
  }
  if (prioridade === 'URGENCIA') {
    return 'Urgência'
  }
  return ''
}
