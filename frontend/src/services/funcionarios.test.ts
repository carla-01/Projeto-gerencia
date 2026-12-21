import { afterEach, describe, expect, it, vi } from 'vitest'
import { removerFuncionario } from './funcionarios'

/** Remoção do acesso do funcionário (US25 - SCRUM-219), com a API simulada. Dados fictícios. */
describe('removerFuncionario', () => {
  afterEach(() => {
    localStorage.clear()
    vi.unstubAllGlobals()
  })

  it('chama o DELETE da rota do funcionário com o token do gestor', async () => {
    localStorage.setItem('filasus.token', 'token-de-teste')
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 204 })
    vi.stubGlobal('fetch', fetchMock)

    await removerFuncionario(7)

    expect(fetchMock).toHaveBeenCalledWith('/api/gestor/funcionarios/7', expect.objectContaining({
      method: 'DELETE',
      headers: expect.objectContaining({ Authorization: 'Bearer token-de-teste' }),
    }))
  })

  it('mostra a mensagem do back-end ao tentar remover o próprio acesso', async () => {
    localStorage.setItem('filasus.token', 'token-de-teste')
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: false,
      status: 409,
      json: async () => ({ mensagem: 'Você não pode remover o seu próprio acesso' }),
    }))

    await expect(removerFuncionario(1)).rejects.toThrow('Você não pode remover o seu próprio acesso')
  })

  it('mostra uma mensagem genérica quando o servidor falha', async () => {
    localStorage.setItem('filasus.token', 'token-de-teste')
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 500, json: async () => ({}) }))

    await expect(removerFuncionario(7)).rejects.toThrow('Não foi possível remover o funcionário agora. Tente de novo.')
  })
})
