import { afterEach, describe, expect, it, vi } from 'vitest'
import { ErroApi, lerCorpoDeErro, requisitar } from './api'

/** Cliente único da API (SCRUM-185). Só com dados fictícios. */

function responder(status: number, corpo: unknown = {}) {
  const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(corpo), { status: status }))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

describe('requisitar', () => {
  afterEach(() => {
    localStorage.clear()
    vi.unstubAllGlobals()
  })

  it('manda o token JWT e o corpo em JSON', async () => {
    localStorage.setItem('filasus.token', 'token-de-teste')
    const fetchMock = responder(201)

    await requisitar('/api/exemplo', { metodo: 'POST', corpo: { id: 1 } })

    expect(fetchMock).toHaveBeenCalledWith('/api/exemplo', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer token-de-teste' },
      body: JSON.stringify({ id: 1 }),
    })
  })

  it('não chama o back-end sem token na rota autenticada', async () => {
    const fetchMock = responder(200)

    await expect(requisitar('/api/exemplo')).rejects.toMatchObject({ tipo: 'sem-login' })
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('transforma 401 e 403 nos erros comuns', async () => {
    localStorage.setItem('filasus.token', 'token-de-teste')

    responder(401)
    await expect(requisitar('/api/exemplo')).rejects.toEqual(new ErroApi('sem-login', 'Sua sessão expirou. Entre de novo.'))

    responder(403)
    await expect(requisitar('/api/exemplo')).rejects.toEqual(new ErroApi('sem-permissao', 'Acesso não permitido'))
  })

  it('avisa quando não consegue conectar', async () => {
    localStorage.setItem('filasus.token', 'token-de-teste')
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))

    await expect(requisitar('/api/exemplo')).rejects.toMatchObject({ tipo: 'sem-conexao' })
  })

  it('na rota pública não manda token e devolve o 401 para o serviço tratar', async () => {
    const fetchMock = responder(401, { mensagem: 'CPF ou senha inválidos' })

    const resposta = await requisitar('/auth/login', { metodo: 'POST', corpo: {}, autenticada: false })

    expect(resposta.status).toBe(401)
    const cabecalhos = fetchMock.mock.calls[0][1].headers as Record<string, string>
    expect(cabecalhos.Authorization).toBeUndefined()
  })

  it('usa o erro do serviço quando ele informa', async () => {
    class ErroDaTela extends Error {}
    localStorage.setItem('filasus.token', 'token-de-teste')
    responder(403)

    await expect(
      requisitar('/api/exemplo', { criarErro: (_falha, mensagem) => new ErroDaTela(mensagem) }),
    ).rejects.toBeInstanceOf(ErroDaTela)
  })
})

describe('lerCorpoDeErro', () => {
  it('lê a mensagem e o campo do back-end', async () => {
    const resposta = new Response(JSON.stringify({ campo: 'cpf', mensagem: 'CPF inválido' }), { status: 400 })
    expect(await lerCorpoDeErro(resposta)).toEqual({ mensagem: 'CPF inválido', campo: 'cpf' })
  })

  it('devolve null quando o corpo não tem mensagem', async () => {
    expect(await lerCorpoDeErro(new Response('erro', { status: 500 }))).toBeNull()
  })
})
