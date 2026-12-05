/**
 * Fila do paciente (US06 - SCRUM-137, US07 - SCRUM-140 e US08 - SCRUM-129).
 *
 * Chama o GET /api/paciente/servicos e o POST /api/paciente/senhas do back-end
 * (SCRUM-136), o GET /api/paciente/senhas (SCRUM-139) e o
 * POST /api/paciente/senhas/{id}/cancelar (SCRUM-43) com o token do paciente.
 */
import { lerCorpoDeErro, requisitar } from './api'
import type { FalhaDaApi, OpcoesRequisicao } from './api'

/** Serviço da tela de escolha. aberta = dentro do horário e com senhas disponíveis hoje. */
export type ServicoDisponivel = {
  id: number
  nome: string
  aberta: boolean
}

/** Senha gerada ao entrar na fila. */
export type SenhaGerada = {
  id: number
  numero: number
  servico: string
  data: string
  status: string
}

/** Senha ativa do paciente com a posição na fila (US07). posicao = pessoasAFrente + 1. */
export type PosicaoNaFila = SenhaGerada & {
  posicao: number
  pessoasAFrente: number
}

/** O que a tela deve fazer com o erro. */
export type TipoErroFila = 'nao-pode-entrar' | 'sem-login' | 'sem-permissao' | 'servidor'

/** Erro com a mensagem que deve aparecer na tela. */
export class ErroFila extends Error {
  tipo: TipoErroFila

  constructor(tipo: TipoErroFila, mensagem: string) {
    super(mensagem)
    this.tipo = tipo
  }
}

function criarErro(falha: FalhaDaApi, mensagem: string): ErroFila {
  if (falha === 'sem-conexao') {
    return new ErroFila('servidor', mensagem)
  }
  return new ErroFila(falha, mensagem)
}

/** Chama a rota e devolve a resposta de sucesso; nos outros casos lança ErroFila. */
async function chamar(caminho: string, mensagemPadrao: string, opcoes: OpcoesRequisicao = {}): Promise<Response> {
  const resposta = await requisitar(caminho, { ...opcoes, criarErro })
  if (resposta.ok) {
    return resposta
  }
  // 404 (serviço não encontrado), 409 (fila fechada ou senha ativa) e 400 trazem a mensagem do back-end.
  if (resposta.status === 404 || resposta.status === 409 || resposta.status === 400) {
    const corpo = await lerCorpoDeErro(resposta)
    throw new ErroFila('nao-pode-entrar', corpo?.mensagem ?? mensagemPadrao)
  }
  throw new ErroFila('servidor', mensagemPadrao)
}

/** GET que devolve uma lista. */
async function buscarLista<T>(caminho: string, mensagemPadrao: string): Promise<T[]> {
  const resposta = await chamar(caminho, mensagemPadrao)
  const lista = await resposta.json()
  if (!Array.isArray(lista)) {
    throw new ErroFila('servidor', mensagemPadrao)
  }
  return lista
}

export function listarServicos(): Promise<ServicoDisponivel[]> {
  return buscarLista('/api/paciente/servicos', 'Não foi possível carregar os serviços. Tente de novo.')
}

/** Senhas ativas de hoje do paciente, com a posição. Lista vazia quando ele não está em nenhuma fila. */
export function listarMinhasSenhas(): Promise<PosicaoNaFila[]> {
  return buscarLista('/api/paciente/senhas', 'Não foi possível carregar a sua posição na fila. Tente de novo.')
}

export async function entrarNaFila(servicoId: number): Promise<SenhaGerada> {
  const resposta = await chamar('/api/paciente/senhas', 'Não foi possível entrar na fila agora. Tente de novo.', {
    metodo: 'POST',
    corpo: { servicoId: servicoId },
  })
  return resposta.json()
}

/** Cancela a senha do paciente (US08). O back-end recusa se o atendimento já começou. */
export async function cancelarSenha(senhaId: number): Promise<SenhaGerada> {
  const resposta = await chamar('/api/paciente/senhas/' + senhaId + '/cancelar',
    'Não foi possível cancelar a senha agora. Tente de novo.', { metodo: 'POST' })
  return resposta.json()
}

/** Só dá para cancelar enquanto a senha está na fila. Depois de chamada, não (CT-US08-02). */
export function podeCancelar(status: string): boolean {
  if (status === 'AGUARDANDO' || status === 'PRESENTE') {
    return true
  }
  return false
}

/** true quando o profissional já chamou: a senha não espera mais na fila (US13). */
export function foiChamado(status: string): boolean {
  if (status === 'CHAMADA' || status === 'EM_ATENDIMENTO') {
    return true
  }
  return false
}
