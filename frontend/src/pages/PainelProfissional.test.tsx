import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'

/**
 * Chamar o próximo (US13 - SCRUM-164), iniciar/finalizar o atendimento (US14 - SCRUM-168), a
 * observação curta ao finalizar (US15 - SCRUM-187) e o paciente pendente recuperado do back-end
 * (SCRUM-178). O back-end é simulado e os dados são fictícios.
 */

const SENHA = {
  id: 41,
  numero: 7,
  servico: 'Clínico',
  nomePaciente: 'Paciente Fictício',
  prioridade: 'IDOSO',
  status: 'CHAMADA',
  chamadaEm: '2026-11-25T12:00:00Z',
}
const CHAMOU = { mensagem: null, senha: SENHA }
const FILA_VAZIA = { mensagem: 'Não há pacientes aguardando', senha: null }
const ATENDIMENTO = {
  id: 9,
  senhaId: 41,
  numero: 7,
  servico: 'Clínico',
  nomePaciente: 'Paciente Fictício',
  status: 'EM_ATENDIMENTO',
  iniciadoEm: '2026-11-25T12:00:00Z',
  finalizadoEm: null,
}
const FINALIZADO = { ...ATENDIMENTO, status: 'ATENDIDA', finalizadoEm: '2026-11-25T12:20:00Z' }

type RespostaSimulada = { status: number; corpo: unknown }

const ROTA_PENDENTE = '/api/profissional/atendimentos/pendente'
const NADA_PENDENTE: RespostaSimulada = { status: 204, corpo: null }

/** Resposta do GET /pendente (SCRUM-178). Cada teste começa sem nada pendente. */
let pendenteNoServidor: RespostaSimulada = NADA_PENDENTE

function responder(resposta: RespostaSimulada): Response {
  if (resposta.status === 204) {
    return new Response(null, { status: 204 })
  }
  return new Response(JSON.stringify(resposta.corpo), {
    status: resposta.status,
    headers: { 'Content-Type': 'application/json' },
  })
}

/**
 * Respostas das outras chamadas da tela, na ordem em que são feitas; a última se repete.
 * O GET /pendente responde à parte, com pendenteNoServidor.
 */
function simularBackEnd(...respostas: RespostaSimulada[]) {
  let quantidade = 0
  return vi.spyOn(globalThis, 'fetch').mockImplementation(async (url) => {
    if (url === ROTA_PENDENTE) {
      return responder(pendenteNoServidor)
    }
    const resposta = respostas[Math.min(quantidade, respostas.length - 1)]
    quantidade++
    return responder(resposta)
  })
}

/** Chamadas feitas pela tela, sem as consultas ao GET /pendente. */
function chamadasDaTela(fetch: ReturnType<typeof simularBackEnd>) {
  return fetch.mock.calls.filter(([url]) => url !== ROTA_PENDENTE)
}

function abrirComo(perfil: string) {
  localStorage.setItem('filasus.token', 'token-de-teste')
  localStorage.setItem('filasus.perfil', perfil)
  render(
    <MemoryRouter initialEntries={['/profissional']}>
      <App />
    </MemoryRouter>,
  )
}

/** Espera a tela terminar a consulta do paciente pendente e clica em "Chamar próximo". */
async function chamarProximo() {
  const botao = screen.getByRole('button', { name: 'Chamar próximo' })
  await waitFor(() => expect(botao).toBeEnabled())
  fireEvent.click(botao)
}

describe('Tela do profissional', () => {
  beforeEach(() => {
    localStorage.clear()
    pendenteNoServidor = NADA_PENDENTE
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('CT-US13-01: chama o próximo e mostra a senha, o paciente e a prioridade', async () => {
    const fetch = simularBackEnd({ status: 200, corpo: CHAMOU })
    abrirComo('PROFISSIONAL')

    await chamarProximo()

    expect(await screen.findByText('007')).toBeInTheDocument()
    expect(screen.getByText('Paciente Fictício')).toBeInTheDocument()
    expect(screen.getByText('Idoso 60+')).toBeInTheDocument()
    const [url, opcoes] = chamadasDaTela(fetch)[0]
    expect(url).toBe('/api/profissional/chamadas')
    expect(opcoes?.method).toBe('POST')
  })

  it('CT-US13-02: com a fila vazia mostra "Não há pacientes aguardando"', async () => {
    simularBackEnd({ status: 200, corpo: FILA_VAZIA })
    abrirComo('PROFISSIONAL')

    await chamarProximo()

    expect(await screen.findByText('Não há pacientes aguardando')).toBeInTheDocument()
    expect(screen.getByText('Nenhum paciente chamado ainda.')).toBeInTheDocument()
  })

  it('mantém o último chamado na tela quando a fila acaba', async () => {
    simularBackEnd({ status: 200, corpo: CHAMOU }, { status: 200, corpo: FILA_VAZIA })
    abrirComo('PROFISSIONAL')

    await chamarProximo()
    await screen.findByText('007')
    await chamarProximo()

    expect(await screen.findByText('Não há pacientes aguardando')).toBeInTheDocument()
    expect(screen.getByText('007')).toBeInTheDocument()
  })

  it('avisa quando o profissional não tem setor', async () => {
    simularBackEnd({
      status: 409,
      corpo: { mensagem: 'Seu usuário não tem setor. Peça ao gestor para configurar' },
    })
    abrirComo('PROFISSIONAL')

    await chamarProximo()

    expect(await screen.findByRole('alert')).toHaveTextContent('Seu usuário não tem setor')
  })

  it('CT-US14-01: inicia e finaliza o atendimento, mostra os horários e tira da fila', async () => {
    const fetch = simularBackEnd(
      { status: 200, corpo: CHAMOU },
      { status: 200, corpo: ATENDIMENTO },
      { status: 200, corpo: FINALIZADO },
    )
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('007')

    fireEvent.click(screen.getByRole('button', { name: 'Iniciar atendimento' }))

    expect(await screen.findByText(/Em atendimento desde/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Iniciar atendimento' })).toBeDisabled()

    fireEvent.click(screen.getByRole('button', { name: 'Finalizar atendimento' }))

    expect(await screen.findByText(/Atendimento finalizado às/)).toHaveTextContent('20 min')
    expect(screen.getByText(/O paciente saiu da fila/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Iniciar atendimento' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Finalizar atendimento' })).not.toBeInTheDocument()
    expect(chamadasDaTela(fetch)[1][0]).toBe('/api/profissional/atendimentos/41/inicio')
    expect(chamadasDaTela(fetch)[2][0]).toBe('/api/profissional/atendimentos/41/fim')
  })

  it('CT-US14-02: finalizar sem iniciar pede para iniciar antes', async () => {
    simularBackEnd(
      { status: 200, corpo: CHAMOU },
      { status: 409, corpo: { mensagem: 'Inicie o atendimento antes de finalizar' } },
    )
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('007')

    fireEvent.click(screen.getByRole('button', { name: 'Finalizar atendimento' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Inicie o atendimento antes de finalizar')
    expect(screen.getByRole('button', { name: 'Iniciar atendimento' })).toBeEnabled()
  })

  it('não chama o próximo enquanto o atendimento está em andamento', async () => {
    simularBackEnd({ status: 200, corpo: CHAMOU }, { status: 200, corpo: ATENDIMENTO })
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('007')

    fireEvent.click(screen.getByRole('button', { name: 'Iniciar atendimento' }))
    await screen.findByText(/Em atendimento desde/)

    expect(screen.getByRole('button', { name: 'Chamar próximo' })).toBeDisabled()
  })

  it('não guarda nada do paciente chamado no navegador', async () => {
    simularBackEnd({ status: 200, corpo: CHAMOU })
    abrirComo('PROFISSIONAL')

    await chamarProximo()
    await screen.findByText('007')

    expect(Object.keys(localStorage).sort()).toEqual(['filasus.perfil', 'filasus.token'])
  })

  it('ao abrir, pergunta ao back-end se há paciente pendente', async () => {
    const fetch = simularBackEnd({ status: 200, corpo: CHAMOU })
    abrirComo('PROFISSIONAL')

    expect(await screen.findByText('Nenhum paciente chamado ainda.')).toBeInTheDocument()
    const [url, opcoes] = fetch.mock.calls[0]
    expect(url).toBe(ROTA_PENDENTE)
    expect(opcoes?.method).toBe('GET')
    expect(screen.getByRole('button', { name: 'Chamar próximo' })).toBeEnabled()
  })

  it('CT-US14-03: em outro computador, recupera o paciente chamado e deixa iniciar', async () => {
    pendenteNoServidor = { status: 200, corpo: { senha: SENHA, atendimento: null } }
    const fetch = simularBackEnd({ status: 200, corpo: ATENDIMENTO })
    abrirComo('PROFISSIONAL')

    expect(await screen.findByText('007')).toBeInTheDocument()
    expect(screen.getByText('Paciente Fictício')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Iniciar atendimento' }))

    expect(await screen.findByText(/Em atendimento desde/)).toBeInTheDocument()
    expect(chamadasDaTela(fetch)[0][0]).toBe('/api/profissional/atendimentos/41/inicio')
  })

  it('CT-US14-03: em outro computador, recupera o atendimento aberto e deixa finalizar', async () => {
    pendenteNoServidor = {
      status: 200,
      corpo: { senha: { ...SENHA, status: 'EM_ATENDIMENTO' }, atendimento: ATENDIMENTO },
    }
    const fetch = simularBackEnd({ status: 200, corpo: FINALIZADO })
    abrirComo('PROFISSIONAL')

    expect(await screen.findByText('007')).toBeInTheDocument()
    expect(screen.getByText(/Em atendimento desde/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Chamar próximo' })).toBeDisabled()
    fireEvent.click(screen.getByRole('button', { name: 'Finalizar atendimento' }))

    expect(await screen.findByText(/Atendimento finalizado às/)).toBeInTheDocument()
    expect(chamadasDaTela(fetch)[0][0]).toBe('/api/profissional/atendimentos/41/fim')
    expect(screen.getByRole('button', { name: 'Chamar próximo' })).toBeEnabled()
  })

  it('CT-US14-04: com paciente pendente, mostra o pedido do back-end e mantém o paciente', async () => {
    const pedido = 'Você ainda não finalizou o atendimento da senha 007. '
      + 'Inicie ou finalize esse atendimento antes de chamar o próximo'
    pendenteNoServidor = { status: 200, corpo: { senha: SENHA, atendimento: null } }
    simularBackEnd({ status: 409, corpo: { mensagem: pedido } })
    abrirComo('PROFISSIONAL')
    await screen.findByText('007')

    await chamarProximo()

    expect(await screen.findByRole('alert')).toHaveTextContent(pedido)
    expect(screen.getByText('007')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Iniciar atendimento' })).toBeEnabled()
  })

  it('CT-US14-04: se o pendente foi chamado em outra aba, ele aparece depois da recusa', async () => {
    const pedido = 'Você ainda não finalizou o atendimento da senha 007. '
      + 'Inicie ou finalize esse atendimento antes de chamar o próximo'
    simularBackEnd({ status: 409, corpo: { mensagem: pedido } })
    abrirComo('PROFISSIONAL')
    await screen.findByText('Nenhum paciente chamado ainda.')
    // Enquanto esta tela estava aberta, o profissional chamou o paciente em outra aba.
    pendenteNoServidor = { status: 200, corpo: { senha: SENHA, atendimento: null } }

    await chamarProximo()

    expect(await screen.findByText('007')).toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent(pedido)
  })

  it('avisa quando não consegue consultar o paciente pendente', async () => {
    pendenteNoServidor = { status: 500, corpo: {} }
    simularBackEnd({ status: 200, corpo: CHAMOU })
    abrirComo('PROFISSIONAL')

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível recuperar o paciente chamado')
    expect(screen.getByRole('button', { name: 'Chamar próximo' })).toBeEnabled()
  })

  it('resposta do pendente fora do formato vira aviso, sem quebrar a tela', async () => {
    pendenteNoServidor = { status: 200, corpo: { token: 'qualquer coisa' } }
    simularBackEnd({ status: 200, corpo: CHAMOU })
    abrirComo('PROFISSIONAL')

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível recuperar o paciente chamado')
    expect(screen.getByText('Nenhum paciente chamado ainda.')).toBeInTheDocument()
  })

  it('sessão expirada ao consultar o pendente volta para o login', async () => {
    pendenteNoServidor = { status: 401, corpo: {} }
    simularBackEnd({ status: 200, corpo: CHAMOU })
    abrirComo('PROFISSIONAL')

    await waitFor(() => expect(localStorage.getItem('filasus.token')).toBeNull())
  })

  it('outro perfil não abre a tela do profissional', () => {
    abrirComo('PACIENTE')

    expect(screen.getByRole('heading', { name: 'Acesso não permitido' })).toBeInTheDocument()
  })
})

describe('US15 - Observação curta ao finalizar', () => {
  beforeEach(() => {
    localStorage.clear()
    pendenteNoServidor = NADA_PENDENTE
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  /** Chama o paciente e inicia o atendimento; a próxima resposta simulada é a do finalizar. */
  async function abrirEmAtendimento(respostaDoFinalizar: RespostaSimulada) {
    const fetch = simularBackEnd({ status: 200, corpo: CHAMOU }, { status: 200, corpo: ATENDIMENTO }, respostaDoFinalizar)
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('007')
    fireEvent.click(screen.getByRole('button', { name: 'Iniciar atendimento' }))
    await screen.findByText(/Em atendimento desde/)
    return fetch
  }

  function escrever(texto: string) {
    fireEvent.change(screen.getByLabelText('Observação (opcional)'), { target: { value: texto } })
  }

  function finalizar() {
    fireEvent.click(screen.getByRole('button', { name: 'Finalizar atendimento' }))
  }

  it('a caixa só aparece com o atendimento em andamento', async () => {
    simularBackEnd({ status: 200, corpo: CHAMOU })
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('007')

    expect(screen.queryByLabelText('Observação (opcional)')).not.toBeInTheDocument()
  })

  it('envia a observação ao finalizar e mostra o que foi registrado', async () => {
    const fetch = await abrirEmAtendimento({
      status: 200,
      corpo: { ...FINALIZADO, observacao: 'Retorno em 30 dias' },
    })

    escrever('  Retorno em 30 dias  ')
    finalizar()

    expect(await screen.findByText(/Atendimento finalizado às/)).toBeInTheDocument()
    expect(screen.getByText('Retorno em 30 dias')).toBeInTheDocument()
    expect(screen.queryByLabelText('Observação (opcional)')).not.toBeInTheDocument()
    const [url, opcoes] = chamadasDaTela(fetch)[2]
    expect(url).toBe('/api/profissional/atendimentos/41/fim')
    expect(opcoes?.method).toBe('POST')
    expect(JSON.parse(String(opcoes?.body))).toEqual({ observacao: 'Retorno em 30 dias' })
    const cabecalhos = opcoes?.headers as Record<string, string>
    expect(cabecalhos['Content-Type']).toBe('application/json')
  })

  it('finaliza sem observação como antes, sem corpo na chamada', async () => {
    const fetch = await abrirEmAtendimento({ status: 200, corpo: FINALIZADO })

    finalizar()

    expect(await screen.findByText(/Atendimento finalizado às/)).toBeInTheDocument()
    expect(screen.queryByText(/Observação:/)).not.toBeInTheDocument()
    const [url, opcoes] = chamadasDaTela(fetch)[2]
    expect(url).toBe('/api/profissional/atendimentos/41/fim')
    expect(opcoes?.body).toBeUndefined()
  })

  it('observação só com espaços conta como sem observação', async () => {
    const fetch = await abrirEmAtendimento({ status: 200, corpo: FINALIZADO })

    escrever('   ')
    finalizar()

    await screen.findByText(/Atendimento finalizado às/)
    expect(chamadasDaTela(fetch)[2][1]?.body).toBeUndefined()
  })

  it('mostra o contador de caracteres', async () => {
    await abrirEmAtendimento({ status: 200, corpo: FINALIZADO })

    expect(screen.getByText('0/500 caracteres')).toBeInTheDocument()
    escrever('Retorno em 30 dias')
    expect(screen.getByText('18/500 caracteres')).toBeInTheDocument()
  })

  it('passando de 500 caracteres mostra o limite e não deixa finalizar', async () => {
    const fetch = await abrirEmAtendimento({ status: 200, corpo: FINALIZADO })

    escrever('a'.repeat(501))

    expect(screen.getByText(/A observação deve ter no máximo 500 caracteres/)).toHaveTextContent('501/500 caracteres')
    expect(screen.getByLabelText('Observação (opcional)')).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByRole('button', { name: 'Finalizar atendimento' })).toBeDisabled()
    finalizar()
    expect(chamadasDaTela(fetch)).toHaveLength(2)

    // Voltando ao limite, pode finalizar de novo.
    escrever('a'.repeat(500))
    expect(screen.queryByText(/A observação deve ter no máximo/)).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Finalizar atendimento' })).toBeEnabled()
  })

  it('mostra a mensagem do back-end quando ele recusa a observação', async () => {
    await abrirEmAtendimento({
      status: 400,
      corpo: { campo: 'observacao', mensagem: 'A observação deve ter no máximo 500 caracteres' },
    })

    escrever('Retorno em 30 dias')
    finalizar()

    expect(await screen.findByRole('alert')).toHaveTextContent('A observação deve ter no máximo 500 caracteres')
    // O texto continua na caixa para o profissional corrigir.
    expect(screen.getByLabelText('Observação (opcional)')).toHaveValue('Retorno em 30 dias')
  })
})

describe('US12 - Chamar novamente o paciente que não veio', () => {
  beforeEach(() => {
    localStorage.clear()
    pendenteNoServidor = NADA_PENDENTE
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  /** Senha chamada com a quantidade de chamadas que o back-end devolve (SCRUM-215). */
  function chamada(quantidadeChamadas: number) {
    return { mensagem: null, senha: { ...SENHA, quantidadeChamadas } }
  }

  it('mostra a 1ª chamada e o botão "Chamar novamente" depois de chamar', async () => {
    simularBackEnd({ status: 200, corpo: chamada(1) })
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('007')

    expect(screen.getByText('1ª chamada de 3')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Chamar novamente' })).toBeEnabled()
  })

  it('chama de novo o mesmo paciente e mostra a 2ª chamada', async () => {
    const fetch = simularBackEnd({ status: 200, corpo: chamada(1) }, { status: 200, corpo: chamada(2) })
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('1ª chamada de 3')

    fireEvent.click(screen.getByRole('button', { name: 'Chamar novamente' }))

    expect(await screen.findByText('2ª chamada de 3')).toBeInTheDocument()
    const [url, opcoes] = chamadasDaTela(fetch)[1]
    expect(url).toBe('/api/profissional/chamadas/41/novamente')
    expect(opcoes?.method).toBe('POST')
  })

  it('na 3ª chamada desativa o botão e pede para a recepção registrar a falta', async () => {
    simularBackEnd({ status: 200, corpo: chamada(2) }, { status: 200, corpo: chamada(3) })
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('2ª chamada de 3')

    fireEvent.click(screen.getByRole('button', { name: 'Chamar novamente' }))

    expect(await screen.findByText(/Chamado 3 vezes/)).toHaveTextContent(
      'peça à recepção para registrar a falta',
    )
    expect(screen.getByRole('button', { name: 'Chamar novamente' })).toBeDisabled()
  })

  it('mostra a mensagem do back-end quando ele recusa a nova chamada', async () => {
    simularBackEnd(
      { status: 200, corpo: chamada(1) },
      { status: 409, corpo: { mensagem: 'A senha 007 já foi chamada 3 vezes. Peça à recepção para marcar a falta' } },
    )
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('1ª chamada de 3')

    fireEvent.click(screen.getByRole('button', { name: 'Chamar novamente' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('já foi chamada 3 vezes')
    expect(screen.getByText('007')).toBeInTheDocument()
  })

  it('o botão some depois de iniciar o atendimento', async () => {
    simularBackEnd({ status: 200, corpo: chamada(1) }, { status: 200, corpo: ATENDIMENTO })
    abrirComo('PROFISSIONAL')
    await chamarProximo()
    await screen.findByText('1ª chamada de 3')

    fireEvent.click(screen.getByRole('button', { name: 'Iniciar atendimento' }))
    await screen.findByText(/Em atendimento desde/)

    expect(screen.queryByRole('button', { name: 'Chamar novamente' })).not.toBeInTheDocument()
    expect(screen.queryByText(/chamada de 3/)).not.toBeInTheDocument()
  })
})
