/**
 * Fila do paciente (US06 - SCRUM-137, US07 - SCRUM-140 e US08 - SCRUM-129).
 *
 * Chama o GET /api/paciente/servicos e o POST /api/paciente/senhas do back-end
 * (SCRUM-136), o GET /api/paciente/senhas (SCRUM-139), o
 * POST /api/paciente/senhas/{id}/cancelar (SCRUM-43) e o canal
 * GET /api/paciente/senhas/{id}/eventos (US17 - SCRUM-192) com o token do paciente.
 */
import { lerCorpoDeErro, requisitar } from './api'
import type { FalhaDaApi, OpcoesRequisicao } from './api'
import { lerEventos } from './sse'

/** Nome do evento do canal em tempo real com a posição nova (FilaTempoRealService). */
export const EVENTO_POSICAO = 'posicao'

/**
 * Tempo sem receber nada pelo canal (nem o heartbeat, que o back-end manda a cada 20 s) para a
 * tela considerar o canal caído (SCRUM-200). Aí ela avisa "Atualização mais lenta", consulta a
 * posição a cada 15 s e tenta reconectar, como numa queda com erro (SCRUM-194).
 */
export const TEMPO_MAXIMO_SEM_DADOS = 30000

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

/**
 * Senha ativa do paciente com a posição na fila (US07). posicao = pessoasAFrente + 1.
 * estimativaMinutos (US16 - SCRUM-189) vem vazio quando o serviço ainda não tem atendimento
 * finalizado hoje: a tela mostra "indisponível" em vez de um número.
 */
export type PosicaoNaFila = SenhaGerada & {
  posicao: number
  pessoasAFrente: number
  estimativaMinutos?: number | null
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

/**
 * Acompanha a senha em tempo real (US17 - SCRUM-193) pelo canal SSE do back-end (SCRUM-192).
 * Cada evento "posicao" traz a senha com a posição nova, no mesmo formato do listarMinhasSenhas.
 *
 * A promessa termina quando o back-end fecha o canal (a senha saiu da fila ou o canal expirou)
 * e falha com ErroFila quando o canal não abre, cai ou fica mudo por TEMPO_MAXIMO_SEM_DADOS
 * (SCRUM-200). sinal fecha o canal quando a tela sai.
 */
export async function acompanharSenha(senhaId: number, aoReceber: (senha: PosicaoNaFila) => void,
  sinal: AbortSignal): Promise<void> {
  const mensagem = 'Não foi possível acompanhar a fila em tempo real.'
  const resposta = await chamar('/api/paciente/senhas/' + senhaId + '/eventos', mensagem, { sinal })
  const tipo = resposta.headers.get('Content-Type') ?? ''
  if (!tipo.startsWith('text/event-stream') || resposta.body === null) {
    throw new ErroFila('servidor', mensagem)
  }
  try {
    await lerEventos(resposta.body, (evento) => {
      if (evento.nome === EVENTO_POSICAO) {
        aoReceber(JSON.parse(evento.dados))
      }
    }, TEMPO_MAXIMO_SEM_DADOS)
  } catch (e) {
    if (sinal.aborted) {
      throw e
    }
    throw new ErroFila('servidor', mensagem)
  }
}

/** Status em que a senha sai da fila de vez: o back-end manda o último evento e fecha o canal. */
export function saiuDaFila(status: string): boolean {
  if (status === 'ATENDIDA' || status === 'CANCELADA' || status === 'FALTOSO') {
    return true
  }
  return false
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
