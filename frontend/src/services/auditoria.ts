import { requisitar } from './api'
import type { Perfil } from './auth'

/**
 * Consulta do log de acessos pelo gestor (US20 - SCRUM-213), nas rotas da SCRUM-212.
 * Só existe leitura: o log não pode ser editado nem apagado.
 */

export type AcaoAuditada = 'CONSULTAR' | 'CRIAR' | 'ALTERAR' | 'EXCLUIR' | 'ANONIMIZAR'

export type RegistroAuditoria = {
  id: number
  usuarioId: number
  usuario: string | null
  perfil: Perfil | null
  /** Instante no formato ISO, em UTC. */
  ocorridoEm: string
  acao: AcaoAuditada
  pacienteId: number | null
}

export type UsuarioDoLog = {
  id: number
  nome: string
  perfil: Perfil
}

/** Datas no formato AAAA-MM-DD; texto vazio quer dizer "sem filtro". */
export type FiltroAuditoria = {
  de: string
  ate: string
  usuarioId: string
}

/** O back-end devolve no máximo esta quantidade de registros por consulta. */
export const LIMITE_DE_REGISTROS = 500

const URL_AUDITORIA = '/api/gestor/auditoria'
const MENSAGEM_DE_ERRO = 'Não foi possível carregar o log agora. Tente de novo.'

export class ErroAuditoria extends Error {}

export async function consultarLog(filtro: FiltroAuditoria): Promise<RegistroAuditoria[]> {
  const parametros = new URLSearchParams()
  for (const [nome, valor] of Object.entries(filtro)) {
    if (valor !== '') {
      parametros.set(nome, valor)
    }
  }
  const consulta = parametros.toString()
  return buscarLista<RegistroAuditoria>(consulta === '' ? URL_AUDITORIA : `${URL_AUDITORIA}?${consulta}`)
}

export async function listarUsuariosDoLog(): Promise<UsuarioDoLog[]> {
  return buscarLista<UsuarioDoLog>(`${URL_AUDITORIA}/usuarios`)
}

async function buscarLista<T>(url: string): Promise<T[]> {
  const resposta = await requisitar(url, {
    metodo: 'GET',
    criarErro: (_falha, mensagem) => new ErroAuditoria(mensagem),
  })
  if (!resposta.ok) {
    throw new ErroAuditoria(MENSAGEM_DE_ERRO)
  }
  const corpo = await resposta.json()
  if (!Array.isArray(corpo)) {
    throw new ErroAuditoria(MENSAGEM_DE_ERRO)
  }
  return corpo
}
