import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import Auditoria from './Auditoria'
import { ErroAuditoria, consultarLog, listarUsuariosDoLog } from '../services/auditoria'
import type { RegistroAuditoria } from '../services/auditoria'

/** US20 - Log de acessos do gestor (SCRUM-213), pela tela. Dados fictícios; a API é simulada. */

vi.mock('../services/auditoria', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../services/auditoria')>()),
  consultarLog: vi.fn(),
  listarUsuariosDoLog: vi.fn(),
}))

const consultarMock = vi.mocked(consultarLog)
const usuariosMock = vi.mocked(listarUsuariosDoLog)

const REGISTRO: RegistroAuditoria = {
  id: 1,
  usuarioId: 7,
  usuario: 'Recepção Fictícia',
  perfil: 'RECEPCIONISTA',
  // 10/11/2026 09:00 no horário da UBS.
  ocorridoEm: '2026-11-10T12:00:00Z',
  acao: 'CONSULTAR',
  pacienteId: 3,
}

function abrirTela() {
  render(
    <MemoryRouter>
      <Auditoria />
    </MemoryRouter>,
  )
}

function preencher(rotulo: string, valor: string) {
  fireEvent.change(screen.getByLabelText(rotulo), { target: { value: valor } })
}

describe('US20 - Auditoria de acessos', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    consultarMock.mockResolvedValue([REGISTRO])
    usuariosMock.mockResolvedValue([{ id: 7, nome: 'Recepção Fictícia', perfil: 'RECEPCIONISTA' }])
  })

  it('CT-US20-01: mostra usuário, data, hora e ação de cada registro', async () => {
    abrirTela()

    const linha = within((await screen.findAllByRole('row'))[1])
    expect(linha.getByText('Recepção Fictícia')).toBeInTheDocument()
    expect(linha.getByText('10/11/2026')).toBeInTheDocument()
    expect(linha.getByText('09:00:00')).toBeInTheDocument()
    expect(linha.getByText('Consultou')).toBeInTheDocument()
    expect(linha.getByText('nº 3')).toBeInTheDocument()
  })

  it('CT-US20-01: filtra por data e por usuário', async () => {
    abrirTela()
    await screen.findByRole('option', { name: 'Recepção Fictícia (Recepcionista)' })

    preencher('De', '2026-11-01')
    preencher('Até', '2026-11-10')
    preencher('Usuário', '7')
    fireEvent.click(screen.getByRole('button', { name: 'Filtrar' }))

    await waitFor(() =>
      expect(consultarMock).toHaveBeenLastCalledWith({ de: '2026-11-01', ate: '2026-11-10', usuarioId: '7' }),
    )
  })

  it('CT-US20-02: não oferece nenhuma ação de editar ou apagar', async () => {
    abrirTela()
    await screen.findByRole('table')

    // O único botão da tela é o de filtrar.
    expect(screen.getAllByRole('button').map((botao) => botao.textContent)).toEqual(['Filtrar'])
  })

  it('mostra uma mensagem quando não há registros', async () => {
    consultarMock.mockResolvedValue([])
    abrirTela()

    expect(await screen.findByText('Nenhum registro encontrado.')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('não consulta quando a data inicial é depois da final', async () => {
    abrirTela()
    await screen.findByRole('table')

    preencher('De', '2026-11-10')
    preencher('Até', '2026-11-01')
    fireEvent.click(screen.getByRole('button', { name: 'Filtrar' }))

    expect(screen.getByRole('alert')).toHaveTextContent('A data inicial precisa ser antes da data final.')
    expect(consultarMock).toHaveBeenCalledTimes(1)
  })

  it('mostra o erro quando o log não carrega', async () => {
    consultarMock.mockRejectedValue(new ErroAuditoria('Não foi possível conectar ao servidor. Tente de novo.'))
    abrirTela()

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível conectar ao servidor.')
  })
})
