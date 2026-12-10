/**
 * Fila do dia no painel da recepção (US02 - SCRUM-38).
 *
 * Chama o GET /api/recepcao/fila com o token da recepcionista. Os erros comuns
 * (sem conexão, 401 e 403) chegam à tela como ErroApi.
 */
import { requisitar } from './api'
import type { PrioridadeSenha } from './checkIn'

export type ItemFila = {
  senhaId: number
  numero: number
  servico: string
  nomePaciente: string
  status: 'AGUARDANDO' | 'PRESENTE'
  prioridade: PrioridadeSenha
}

type RespostaFila = {
  usuarioId: string
  fila: ItemFila[]
}

export async function buscarFilaDoDia(sinal?: AbortSignal): Promise<ItemFila[]> {
  const resposta = await requisitar('/api/recepcao/fila', { sinal: sinal })
  if (!resposta.ok) {
    throw new Error('Não foi possível carregar a fila.')
  }
  const dados: RespostaFila = await resposta.json()
  return dados.fila
}
