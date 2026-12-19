/**
 * Fila do dia no painel da recepção (US02 - SCRUM-38) e registro de falta (US12 - SCRUM-216).
 *
 * Chama o GET /api/recepcao/fila e o PUT /api/recepcao/senhas/{id}/falta com o token da
 * recepcionista. Os erros comuns (sem conexão, 401 e 403) chegam à tela como ErroApi.
 */
import { lerCorpoDeErro, requisitar } from './api'
import type { PrioridadeSenha } from './checkIn'

/** Chamadas sem o paciente aparecer para a recepção poder registrar a falta (US12). */
export const CHAMADAS_PARA_FALTA = 3

export const MENSAGEM_FALTA_PADRAO = 'Não foi possível registrar a falta. Tente de novo.'

export type ItemFila = {
  senhaId: number
  numero: number
  servico: string
  nomePaciente: string
  status: 'AGUARDANDO' | 'PRESENTE' | 'CHAMADA'
  prioridade: PrioridadeSenha
  /** 0 para quem ainda espera; de 1 a 3 para quem foi chamado (US12). */
  quantidadeChamadas: number
}

type RespostaFila = {
  usuarioId: string
  fila: ItemFila[]
}

/** Erro do registro de falta com a mensagem do back-end (409 e 404). */
export class ErroFalta extends Error {}

export async function buscarFilaDoDia(sinal?: AbortSignal): Promise<ItemFila[]> {
  const resposta = await requisitar('/api/recepcao/fila', { sinal: sinal })
  if (!resposta.ok) {
    throw new Error('Não foi possível carregar a fila.')
  }
  const dados: RespostaFila = await resposta.json()
  return dados.fila
}

/** A falta só pode ser registrada para a senha chamada 3 vezes (US12). */
export function podeRegistrarFalta(item: ItemFila): boolean {
  return item.status === 'CHAMADA' && item.quantidadeChamadas >= CHAMADAS_PARA_FALTA
}

/** Marca a senha como faltosa. Lança ErroFalta com a mensagem do back-end quando ele recusa. */
export async function registrarFalta(senhaId: number): Promise<void> {
  const resposta = await requisitar('/api/recepcao/senhas/' + senhaId + '/falta', { metodo: 'PUT' })
  if (resposta.ok) {
    return
  }
  if (resposta.status === 404 || resposta.status === 409) {
    const erro = await lerCorpoDeErro(resposta)
    throw new ErroFalta(erro?.mensagem ?? MENSAGEM_FALTA_PADRAO)
  }
  throw new ErroFalta(MENSAGEM_FALTA_PADRAO)
}
