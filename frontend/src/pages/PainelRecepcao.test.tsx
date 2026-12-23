import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import PainelRecepcao from './PainelRecepcao'

const maria = {
  senhaId: 31,
  numero: 7,
  servico: 'Clínico',
  nomePaciente: 'Maria Fictícia',
  status: 'AGUARDANDO',
  prioridade: 'IDOSO',
  quantidadeChamadas: 0,
}

function chamado(senhaId: number, numero: number, nome: string, quantidadeChamadas: number) {
  return { senhaId, numero, servico: 'Clínico', nomePaciente: nome, status: 'CHAMADA', prioridade: 'NENHUMA',
    quantidadeChamadas }
}

const senhaDaBusca = {
  id: 31,
  numero: 7,
  servico: 'Clínico',
  nomePaciente: 'Maria Fictícia',
  cpfMascarado: '529.***.***-25',
  status: 'AGUARDANDO',
  prioridade: 'NENHUMA',
  checkinEm: null,
}

function responder(corpo: object) {
  return { ok: true, status: 200, json: async () => corpo } as Response
}

function abrirPainel() {
  render(
    <MemoryRouter>
      <PainelRecepcao />
    </MemoryRouter>,
  )
}

describe('Fila do dia no painel da recepção (SCRUM-177)', () => {
  beforeEach(() => {
    localStorage.setItem('filasus.token', 'token-de-teste')
  })

  afterEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('mostra número, nome, serviço, situação e prioridade de cada pessoa', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(responder({ usuarioId: '7', fila: [maria] }))

    abrirPainel()

    expect(await screen.findByText('Maria Fictícia')).toBeInTheDocument()
    expect(screen.getByText('007')).toBeInTheDocument()
    expect(screen.getByText('Clínico')).toBeInTheDocument()
    expect(screen.getByText('Aguardando')).toBeInTheDocument()
    expect(screen.getByText('Idoso 60+')).toBeInTheDocument()
    expect(screen.queryByText('Nenhuma pessoa na fila.')).not.toBeInTheDocument()
  })

  it('busca a fila de novo depois de confirmar a presença', async () => {
    let presente = false
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (url) => {
      if (url === '/api/recepcao/check-in/busca') {
        return responder({ pacienteId: 1, nomePaciente: 'Maria Fictícia', mensagem: '', senhas: [senhaDaBusca] })
      }
      if (url === '/api/recepcao/senhas/31/check-in') {
        presente = true
        return responder({ ...senhaDaBusca, status: 'PRESENTE', checkinEm: '2026-11-24T12:00:00Z' })
      }
      return responder({ usuarioId: '7', fila: presente ? [{ ...maria, status: 'PRESENTE' }] : [] })
    })
    abrirPainel()

    expect(await screen.findByText('Nenhuma pessoa na fila.')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('CPF ou número da senha'), { target: { value: '7' } })
    fireEvent.click(screen.getByRole('button', { name: 'Buscar' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Confirmar presença' }))

    expect(await screen.findByText('Idoso 60+')).toBeInTheDocument()
    expect(screen.queryByText('Nenhuma pessoa na fila.')).not.toBeInTheDocument()
  })
})

describe('Registrar falta no painel da recepção (US12 - SCRUM-216)', () => {
  beforeEach(() => {
    localStorage.setItem('filasus.token', 'token-de-teste')
  })

  afterEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('habilita o botão só depois da 3ª chamada', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(responder({
      usuarioId: '7',
      fila: [chamado(40, 3, 'João Fictício', 3), chamado(41, 4, 'Ana Fictícia', 2), maria],
    }))

    abrirPainel()

    expect(await screen.findByText('Chamado 3x')).toBeInTheDocument()
    expect(screen.getByText('Chamado 2x')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Registrar falta da senha 003' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Registrar falta da senha 004' })).toBeDisabled()
    // Ainda não foi chamada: desabilitado.
    expect(screen.getByRole('button', { name: 'Registrar falta da senha 007' })).toBeDisabled()
  })

  it('tira o paciente da lista depois de registrar a falta', async () => {
    let faltou = false
    const fetch = vi.spyOn(globalThis, 'fetch').mockImplementation(async (url, init) => {
      if (url === '/api/recepcao/senhas/40/falta' && init?.method === 'PUT') {
        faltou = true
        return responder({ id: 40, numero: 3, servico: 'Clínico', status: 'FALTOSO', quantidadeChamadas: 3 })
      }
      return responder({ usuarioId: '7', fila: faltou ? [maria] : [chamado(40, 3, 'João Fictício', 3), maria] })
    })
    abrirPainel()

    fireEvent.click(await screen.findByRole('button', { name: 'Registrar falta da senha 003' }))

    await waitFor(() => expect(screen.queryByText('João Fictício')).not.toBeInTheDocument())
    expect(screen.getByText('Maria Fictícia')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/recepcao/senhas/40/falta', expect.objectContaining({ method: 'PUT' }))
  })

  it('mostra a mensagem do servidor quando a falta é recusada e mantém o paciente', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (url) => {
      if (url === '/api/recepcao/senhas/40/falta') {
        return { ok: false, status: 409, json: async () => ({
          mensagem: 'Só é possível marcar falta em uma senha chamada que ainda não foi atendida' }) } as Response
      }
      return responder({ usuarioId: '7', fila: [chamado(40, 3, 'João Fictício', 3)] })
    })
    abrirPainel()

    fireEvent.click(await screen.findByRole('button', { name: 'Registrar falta da senha 003' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Só é possível marcar falta em uma senha chamada que ainda não foi atendida')
    expect(screen.getByText('João Fictício')).toBeInTheDocument()
  })
})
