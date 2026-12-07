/**
 * Iniciar e finalizar o atendimento (US14 - SCRUM-168) e a observação curta ao finalizar
 * (US15 - SCRUM-187).
 *
 * Chama o POST /api/profissional/atendimentos/{senhaId}/inicio e /fim (SCRUM-167 e SCRUM-186)
 * com o token do profissional. Os erros usam o mesmo ErroChamada da tela.
 *
 * Para a tela não perder o paciente ao recarregar, o navegador guarda só o id da senha
 * em andamento (nenhum dado do paciente) e a tela consulta o GET /{senhaId} ao abrir.
 */
import { CHAVE_SENHA_EM_ANDAMENTO } from './auth'
import { requisitarProfissional } from './chamada'
import type { SenhaChamada } from './chamada'

/** Limite da observação curta, o mesmo do back-end (US15 - SCRUM-186). */
export const TAMANHO_MAXIMO_OBSERVACAO = 500

/**
 * Atendimento depois de iniciar ou finalizar. finalizadoEm vem nulo enquanto não termina.
 * observacao vem nula quando o profissional não escreveu nada (US15).
 */
export type Atendimento = {
  id: number
  senhaId: number
  numero: number
  servico: string
  nomePaciente: string
  status: string
  iniciadoEm: string
  finalizadoEm: string | null
  observacao?: string | null
}

/** Senha chamada e o atendimento dela (nulo enquanto não foi iniciado). */
export type SenhaEmAndamento = {
  senha: SenhaChamada
  atendimento: Atendimento | null
}

async function enviar(senhaId: number, acao: 'inicio' | 'fim', mensagemPadrao: string, corpo?: object): Promise<Atendimento> {
  const resposta = await requisitarProfissional(`/api/profissional/atendimentos/${senhaId}/${acao}`, {
    metodo: 'POST',
    mensagemPadrao: mensagemPadrao,
    rotaDeSenha: true,
    corpo: corpo,
  })
  return resposta.json()
}

/** Situação atual da senha e do atendimento, para recuperar a tela depois de recarregar. */
export async function consultarSenhaEmAndamento(senhaId: number): Promise<SenhaEmAndamento> {
  const resposta = await requisitarProfissional(`/api/profissional/atendimentos/${senhaId}`, {
    metodo: 'GET',
    mensagemPadrao: 'Não foi possível recuperar o paciente chamado. Tente de novo.',
    rotaDeSenha: true,
  })
  return resposta.json()
}

export function guardarSenhaEmAndamento(senhaId: number): void {
  localStorage.setItem(CHAVE_SENHA_EM_ANDAMENTO, String(senhaId))
}

/** Id da senha chamada que ainda não foi finalizada, ou null. */
export function obterSenhaEmAndamento(): number | null {
  const valor = Number(localStorage.getItem(CHAVE_SENHA_EM_ANDAMENTO))
  if (Number.isInteger(valor) && valor > 0) {
    return valor
  }
  return null
}

export function esquecerSenhaEmAndamento(): void {
  localStorage.removeItem(CHAVE_SENHA_EM_ANDAMENTO)
}

export function iniciarAtendimento(senhaId: number): Promise<Atendimento> {
  return enviar(senhaId, 'inicio', 'Não foi possível iniciar o atendimento agora. Tente de novo.')
}

/**
 * Finaliza o atendimento. A observação é opcional (US15): vazia ou só com espaços, a chamada
 * vai sem corpo, como na US14.
 */
export function finalizarAtendimento(senhaId: number, observacao = ''): Promise<Atendimento> {
  const texto = observacao.trim()
  let corpo: object | undefined
  if (texto !== '') {
    corpo = { observacao: texto }
  }
  return enviar(senhaId, 'fim', 'Não foi possível finalizar o atendimento agora. Tente de novo.', corpo)
}
