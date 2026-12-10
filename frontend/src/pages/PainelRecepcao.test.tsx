import { fireEvent, render, screen } from '@testing-library/react'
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
