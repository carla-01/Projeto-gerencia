/**
 * Cliente único da API do FilaSUS (SCRUM-185).
 *
 * Todas as chamadas ao back-end passam por aqui: a URL base, o token JWT e o tratamento
 * comum de falha de conexão, 401 (sessão expirada) e 403 (acesso não permitido) ficam
 * num lugar só. Cada serviço cuida apenas das respostas próprias da sua rota.
 */
import { obterToken } from './auth'

/**
 * Endereço do back-end. Vazio por padrão: em desenvolvimento o proxy do Vite manda /auth,
 * /api e /pacientes para a porta 8080. Pode ser trocado com VITE_API_URL no .env.local.
 */
export const URL_BASE_API = import.meta.env.VITE_API_URL ?? ''

export const MENSAGEM_SEM_CONEXAO = 'Não foi possível conectar ao servidor. Tente de novo.'
export const MENSAGEM_SESSAO_EXPIRADA = 'Sua sessão expirou. Entre de novo.'
export const MENSAGEM_SEM_PERMISSAO = 'Acesso não permitido'

/** Falhas que são iguais em todas as rotas. */
export type FalhaDaApi = 'sem-conexao' | 'sem-login' | 'sem-permissao'

/** Erro padrão do cliente, usado quando o serviço não informa o próprio erro. */
export class ErroApi extends Error {
  tipo: FalhaDaApi

  constructor(tipo: FalhaDaApi, mensagem: string) {
    super(mensagem)
    this.tipo = tipo
  }
}

export type OpcoesRequisicao = {
  /** Sem método, o fetch faz um GET. */
  metodo?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  /** Enviado como JSON. */
  corpo?: unknown
  /**
   * false nas rotas públicas (login e autocadastro): não manda token e deixa o 401 e o
   * 403 para o serviço tratar. Padrão: true.
   */
  autenticada?: boolean
  /** Para cancelar a chamada quando a tela fecha. */
  sinal?: AbortSignal
  /**
   * Cria o erro que a tela do serviço entende (ErroFila, ErroChamada...). Sem ele, o
   * cliente lança ErroApi.
   */
  criarErro?: (falha: FalhaDaApi, mensagem: string) => Error
}

function erroPadrao(falha: FalhaDaApi, mensagem: string): Error {
  return new ErroApi(falha, mensagem)
}

/**
 * Faz a chamada e devolve a resposta para o serviço ler o corpo e tratar os outros status.
 * Lança o erro do serviço quando não há conexão e, nas rotas autenticadas, quando não há
 * token, a sessão expirou (401) ou o perfil não pode usar a rota (403).
 */
export async function requisitar(caminho: string, opcoes: OpcoesRequisicao = {}): Promise<Response> {
  const criarErro = opcoes.criarErro ?? erroPadrao
  const autenticada = opcoes.autenticada ?? true

  const cabecalhos: Record<string, string> = {}
  if (opcoes.corpo !== undefined) {
    cabecalhos['Content-Type'] = 'application/json'
  }
  if (autenticada) {
    const token = obterToken()
    if (token === null) {
      // Sem token o back-end responderia 401: nem chega a chamar.
      throw criarErro('sem-login', MENSAGEM_SESSAO_EXPIRADA)
    }
    cabecalhos.Authorization = 'Bearer ' + token
  }

  const init: RequestInit = { headers: cabecalhos }
  if (opcoes.metodo !== undefined) {
    init.method = opcoes.metodo
  }
  if (opcoes.corpo !== undefined) {
    init.body = JSON.stringify(opcoes.corpo)
  }
  if (opcoes.sinal !== undefined) {
    init.signal = opcoes.sinal
  }

  let resposta: Response
  try {
    resposta = await fetch(URL_BASE_API + caminho, init)
  } catch (e) {
    // Tela fechada no meio da chamada: repassa o AbortError para quem cancelou.
    if (opcoes.sinal?.aborted) {
      throw e
    }
    throw criarErro('sem-conexao', MENSAGEM_SEM_CONEXAO)
  }

  if (autenticada && resposta.status === 401) {
    throw criarErro('sem-login', MENSAGEM_SESSAO_EXPIRADA)
  }
  if (autenticada && resposta.status === 403) {
    throw criarErro('sem-permissao', MENSAGEM_SEM_PERMISSAO)
  }
  return resposta
}

/** Erro que o back-end explica no corpo: { "mensagem": "...", "campo": "cpf" }. */
export type CorpoDeErro = {
  mensagem: string
  campo: string | null
}

/** Lê a mensagem de erro do back-end. Devolve null se o corpo não tiver mensagem. */
export async function lerCorpoDeErro(resposta: Response): Promise<CorpoDeErro | null> {
  try {
    const corpo = await resposta.json()
    if (typeof corpo?.mensagem !== 'string') {
      return null
    }
    return { mensagem: corpo.mensagem, campo: typeof corpo.campo === 'string' ? corpo.campo : null }
  } catch {
    return null
  }
}
