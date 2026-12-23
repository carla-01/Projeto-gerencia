/**
 * Login do FilaSUS (US01 - SCRUM-37).
 *
 * Chama o POST /auth/login do back-end e guarda o token no navegador.
 */
import { requisitar } from './api'

export type Perfil = 'PACIENTE' | 'RECEPCIONISTA' | 'PROFISSIONAL' | 'GESTOR'

type RespostaLogin = {
  token: string
  perfil: Perfil
}

const CHAVE_TOKEN = 'filasus.token'
const CHAVE_PERFIL = 'filasus.perfil'
/**
 * Id da senha em andamento que a tela do profissional guardava até o SCRUM-178. Não é mais
 * usado: só é apagado no logout, para não sobrar nos navegadores que já o tinham.
 */
const CHAVE_SENHA_EM_ANDAMENTO_ANTIGA = 'filasus.senhaEmAndamento'

export function obterToken(): string | null {
  return localStorage.getItem(CHAVE_TOKEN)
}

export function obterPerfil(): Perfil | null {
  const perfil = localStorage.getItem(CHAVE_PERFIL)
  if (perfil === 'PACIENTE' || perfil === 'RECEPCIONISTA' || perfil === 'PROFISSIONAL' || perfil === 'GESTOR') {
    return perfil
  }
  return null
}

export function estaAutenticado(): boolean {
  return obterToken() !== null && obterPerfil() !== null
}

export function fazerLogout(): void {
  localStorage.removeItem(CHAVE_TOKEN)
  localStorage.removeItem(CHAVE_PERFIL)
  localStorage.removeItem(CHAVE_SENHA_EM_ANDAMENTO_ANTIGA)
}

/** Erro com a mensagem que deve aparecer na tela. */
export class ErroLogin extends Error {}

/**
 * Envia CPF (ou e-mail) e senha. Se der certo, guarda o token e devolve o perfil.
 * Se der errado, lança ErroLogin com a mensagem para mostrar ao usuário.
 */
export async function fazerLogin(login: string, senha: string): Promise<Perfil> {
  const resposta = await requisitar('/auth/login', {
    metodo: 'POST',
    corpo: { login: login, senha: senha },
    autenticada: false,
    criarErro: (_falha, mensagem) => new ErroLogin(mensagem),
  })

  if (resposta.status === 401) {
    // O back-end manda sempre "CPF ou senha inválidos" (não revela se o CPF existe).
    const corpo = await resposta.json()
    throw new ErroLogin(corpo.mensagem)
  }

  if (resposta.status === 400) {
    throw new ErroLogin('Preencha o CPF ou e-mail e a senha.')
  }

  if (!resposta.ok) {
    throw new ErroLogin('Não foi possível entrar agora. Tente de novo.')
  }

  const dados: RespostaLogin = await resposta.json()
  localStorage.setItem(CHAVE_TOKEN, dados.token)
  localStorage.setItem(CHAVE_PERFIL, dados.perfil)
  return dados.perfil
}

/** Endereço da tela inicial de cada perfil. */
export function telaInicialDoPerfil(perfil: Perfil): string {
  if (perfil === 'PACIENTE') {
    return '/paciente'
  }
  if (perfil === 'RECEPCIONISTA') {
    return '/recepcao'
  }
  if (perfil === 'PROFISSIONAL') {
    return '/profissional'
  }
  return '/gestor'
}
