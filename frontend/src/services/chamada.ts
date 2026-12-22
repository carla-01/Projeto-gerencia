/**
 * "Chamar próximo" do profissional de saúde (US13 - SCRUM-164).
 *
 * Chama o POST /api/profissional/chamadas (SCRUM-162) com o token do profissional.
 */
import { lerCorpoDeErro, requisitar } from './api'
import type { FalhaDaApi } from './api'
import type { PrioridadeSenha } from './checkIn'

/** Senha que acabou de ser chamada. */
export type SenhaChamada = {
  id: number
  numero: number
  servico: string
  nomePaciente: string
  prioridade: PrioridadeSenha
  status: string
  chamadaEm: string
  /** Quantas vezes a senha foi chamada (US12 - SCRUM-215): 1 na primeira, até 3. */
  quantidadeChamadas?: number
}

/** Com a fila vazia, senha vem nula e mensagem explica. */
export type ResultadoChamada = {
  mensagem: string | null
  senha: SenhaChamada | null
}

/** O que a tela deve fazer com o erro. 'nao-encontrada': a senha não existe ou é de outro setor (US14). */
export type TipoErroChamada = 'aviso' | 'sem-login' | 'sem-permissao' | 'nao-encontrada'

/** Erro com a mensagem que deve aparecer na tela. */
export class ErroChamada extends Error {
  tipo: TipoErroChamada

  constructor(tipo: TipoErroChamada, mensagem: string) {
    super(mensagem)
    this.tipo = tipo
  }
}

function criarErro(falha: FalhaDaApi, mensagem: string): ErroChamada {
  if (falha === 'sem-conexao') {
    return new ErroChamada('aviso', mensagem)
  }
  return new ErroChamada(falha, mensagem)
}

type OpcoesProfissional = {
  metodo: 'GET' | 'POST'
  mensagemPadrao: string
  /** true nas rotas de uma senha (US14): o 404 vira 'nao-encontrada'. */
  rotaDeSenha?: boolean
  /** Enviado como JSON, por exemplo a observação ao finalizar (US15). */
  corpo?: unknown
}

/**
 * Chamada às rotas do profissional (US13 e US14). Devolve a resposta de sucesso; nos
 * outros casos lança ErroChamada.
 */
export async function requisitarProfissional(caminho: string, opcoes: OpcoesProfissional): Promise<Response> {
  const resposta = await requisitar(caminho, { metodo: opcoes.metodo, corpo: opcoes.corpo, criarErro })
  if (resposta.ok) {
    return resposta
  }
  // 400: dado recusado, por exemplo a observação com mais de 500 caracteres (US15).
  // 404: a senha não existe ou é de outro setor. 409: profissional sem setor ou, por exemplo,
  // "Inicie o atendimento antes de finalizar". A mensagem vem do back-end.
  if (opcoes.rotaDeSenha && resposta.status === 404) {
    const corpo = await lerCorpoDeErro(resposta)
    throw new ErroChamada('nao-encontrada', corpo?.mensagem ?? opcoes.mensagemPadrao)
  }
  if (resposta.status === 400 || resposta.status === 409) {
    const corpo = await lerCorpoDeErro(resposta)
    throw new ErroChamada('aviso', corpo?.mensagem ?? opcoes.mensagemPadrao)
  }
  throw new ErroChamada('aviso', opcoes.mensagemPadrao)
}

/**
 * "Chamar novamente" o paciente que não apareceu (US12 - SCRUM-216), pelo
 * POST /api/profissional/chamadas/{senhaId}/novamente (SCRUM-215). Cada chamada soma 1 em
 * quantidadeChamadas; depois da 3ª, o back-end recusa (409) e a recepção pode registrar a falta.
 */
export async function chamarNovamente(senhaId: number): Promise<ResultadoChamada> {
  const resposta = await requisitarProfissional(`/api/profissional/chamadas/${senhaId}/novamente`, {
    metodo: 'POST',
    mensagemPadrao: 'Não foi possível chamar o paciente de novo agora. Tente de novo.',
    rotaDeSenha: true,
  })
  return resposta.json()
}

export async function chamarProximo(): Promise<ResultadoChamada> {
  const resposta = await requisitarProfissional('/api/profissional/chamadas', {
    metodo: 'POST',
    mensagemPadrao: 'Não foi possível chamar o próximo agora. Tente de novo.',
  })
  return resposta.json()
}
