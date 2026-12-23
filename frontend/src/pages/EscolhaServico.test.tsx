import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'

/**
 * Área do paciente: entrada na fila (US06 - SCRUM-137) e posição na fila (US07 - SCRUM-140).
 * O back-end é simulado: o fetch devolve o que o GET /api/paciente/servicos, o
 * GET /api/paciente/senhas e o POST /api/paciente/senhas devolveriam. Só com dados fictícios.
 */

const SERVICOS = [
  { id: 1, nome: 'Clínico', aberta: true },
  { id: 2, nome: 'Odontologia', aberta: false },
]

const SENHA_CLINICO = {
  id: 9,
  numero: 6,
  servico: 'Clínico',
  data: '2026-11-10',
  status: 'AGUARDANDO',
  posicao: 3,
  pessoasAFrente: 2,
}

type RespostaSimulada = { status: number; corpo: unknown }

type BackEndSimulado = {
  servicos?: unknown
  /** Respostas do GET /api/paciente/senhas, na ordem; a última se repete. */
  senhas?: RespostaSimulada[]
  entrada?: RespostaSimulada
  /** Resposta do POST /api/paciente/senhas/{id}/cancelar (US08). */
  cancelamento?: RespostaSimulada
  /**
   * Canais SSE da US17, um por abertura, na ordem. Sem canal, a rota /eventos responde JSON,
   * como um back-end sem tempo real, e a tela fica na consulta periódica.
   */
  canais?: CanalSimulado[]
}

/** Canal SSE simulado (US17): o teste manda os eventos e fecha ou derruba a conexão quando quiser. */
type CanalSimulado = {
  corpo: ReadableStream<Uint8Array>
  enviar: (senha: unknown) => void
  /** O back-end fecha o canal normalmente (a senha saiu da fila). */
  fechar: () => void
  /** A rede cai no meio do canal. */
  cair: () => void
  /** O heartbeat do back-end (comentário ":ping"), que mostra que o canal está vivo. */
  ping: () => void
}

function criarCanal(): CanalSimulado {
  let controlador: ReadableStreamDefaultController<Uint8Array> | undefined
  const corpo = new ReadableStream<Uint8Array>({
    start(c) {
      controlador = c
    },
  })
  const codificador = new TextEncoder()
  return {
    corpo,
    enviar: (senha) => controlador?.enqueue(codificador.encode('event:posicao\ndata:' + JSON.stringify(senha) + '\n\n')),
    fechar: () => controlador?.close(),
    cair: () => controlador?.error(new TypeError('conexão perdida')),
    ping: () => controlador?.enqueue(codificador.encode(':ping\n\n')),
  }
}

function simularBackEnd({
  servicos = SERVICOS,
  senhas = [{ status: 200, corpo: [] }],
  entrada = { status: 201, corpo: {} },
  cancelamento = { status: 200, corpo: {} },
  canais = [],
}: BackEndSimulado = {}) {
  let consultasDeSenha = 0
  let canaisAbertos = 0
  return vi.spyOn(globalThis, 'fetch').mockImplementation(async (url, opcoes) => {
    let resposta: RespostaSimulada = { status: 200, corpo: servicos }
    if (String(url).endsWith('/eventos') && canaisAbertos < canais.length) {
      const canal = canais[canaisAbertos]
      canaisAbertos++
      return new Response(canal.corpo, { status: 200, headers: { 'Content-Type': 'text/event-stream' } })
    }
    if (String(url).endsWith('/cancelar')) {
      resposta = cancelamento
    } else if (url === '/api/paciente/senhas' && opcoes?.method === 'POST') {
      resposta = entrada
    } else if (url === '/api/paciente/senhas') {
      resposta = senhas[Math.min(consultasDeSenha, senhas.length - 1)]
      consultasDeSenha++
    }
    return new Response(JSON.stringify(resposta.corpo), {
      status: resposta.status,
      headers: { 'Content-Type': 'application/json' },
    })
  })
}

function abrirComoPaciente() {
  localStorage.setItem('filasus.token', 'token-paciente')
  localStorage.setItem('filasus.perfil', 'PACIENTE')
  render(
    <MemoryRouter initialEntries={['/paciente']}>
      <App />
    </MemoryRouter>,
  )
}

describe('Área do paciente', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  describe('Cabeçalho e frase de abertura', () => {
    it('mostra a marca e o botão Sair no lugar do menu provisório', async () => {
      simularBackEnd()
      abrirComoPaciente()

      expect(screen.getByText('FilaSUS')).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Sair' })).toBeInTheDocument()
      expect(screen.queryByRole('link', { name: 'Gestor' })).not.toBeInTheDocument()
      await screen.findByText('Clínico')
    })

    it('Sair apaga o login e leva para a tela de entrada', async () => {
      simularBackEnd()
      abrirComoPaciente()

      fireEvent.click(screen.getByRole('button', { name: 'Sair' }))

      expect(await screen.findByRole('heading', { name: 'Bem-vindo ao FilaSUS' })).toBeInTheDocument()
      expect(localStorage.getItem('filasus.token')).toBeNull()
    })

    it('sem senha, pede para escolher o serviço', async () => {
      simularBackEnd()
      abrirComoPaciente()

      expect(await screen.findByText('Escolha o serviço e entre na fila pelo celular.')).toBeInTheDocument()
    })

    it('com senha, mostra a frase de acompanhamento', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [SENHA_CLINICO] }] })
      abrirComoPaciente()

      expect(await screen.findByText('Acompanhe sua vez de onde estiver.')).toBeInTheDocument()
      expect(screen.queryByText('Escolha o serviço e entre na fila pelo celular.')).not.toBeInTheDocument()
    })

    // O smoke do CI roda a qualquer hora e espera este texto mesmo com a fila fechada (CT-US07-02).
    it('mantém "Entrar na fila" desabilitado no serviço de fila fechada', async () => {
      simularBackEnd()
      abrirComoPaciente()

      const botao = await screen.findByRole('button', { name: 'Entrar na fila de Odontologia' })
      expect(botao).toHaveTextContent('Entrar na fila')
      expect(botao).toBeDisabled()
    })
  })

  describe('US06 - Entrar na fila', () => {
    it('mostra os serviços de hoje dizendo se a fila está aberta', async () => {
      const fetch = simularBackEnd()
      abrirComoPaciente()

      expect(screen.getByRole('heading', { name: 'Área do paciente' })).toBeInTheDocument()
      expect(await screen.findByText('Clínico')).toBeInTheDocument()
      expect(screen.getByText('Odontologia')).toBeInTheDocument()
      expect(screen.getByText('Fila aberta')).toBeInTheDocument()
      expect(screen.getByText('Fila fechada')).toBeInTheDocument()

      const chamada = fetch.mock.calls.find(([url]) => url === '/api/paciente/servicos')
      const cabecalhos = chamada?.[1]?.headers as Record<string, string>
      expect(cabecalhos.Authorization).toBe('Bearer token-paciente')
    })

    it('não deixa entrar na fila de um serviço fechado', async () => {
      simularBackEnd()
      abrirComoPaciente()

      expect(await screen.findByRole('button', { name: 'Entrar na fila de Odontologia' })).toBeDisabled()
      expect(screen.getByRole('button', { name: 'Entrar na fila de Clínico' })).toBeEnabled()
    })

    it('entra na fila e mostra a senha com a posição', async () => {
      const fetch = simularBackEnd({
        senhas: [
          { status: 200, corpo: [] },
          { status: 200, corpo: [SENHA_CLINICO] },
        ],
        entrada: { status: 201, corpo: { id: 9, numero: 6, servico: 'Clínico', data: '2026-11-10', status: 'AGUARDANDO' } },
      })
      abrirComoPaciente()

      fireEvent.click(await screen.findByRole('button', { name: 'Entrar na fila de Clínico' }))

      expect(await screen.findByText('Você entrou na fila de Clínico.')).toHaveAttribute('role', 'status')
      expect(await screen.findByRole('heading', { name: 'Sua senha' })).toBeInTheDocument()
      expect(screen.getByText('6')).toBeInTheDocument()
      expect(screen.getByText('3º')).toBeInTheDocument()
      expect(screen.getByText(/Senha de 10\/11\/2026/)).toBeInTheDocument()

      // Confere o que foi enviado: o serviço escolhido, com o token do paciente.
      const envio = fetch.mock.calls.find(([, opcoes]) => opcoes?.method === 'POST')
      expect(envio?.[0]).toBe('/api/paciente/senhas')
      expect(JSON.parse(String(envio?.[1]?.body))).toEqual({ servicoId: 1 })
    })

    it('mostra "Fila fechada" quando a fila fecha antes de o paciente entrar', async () => {
      simularBackEnd({ entrada: { status: 409, corpo: { mensagem: 'Fila fechada' } } })
      abrirComoPaciente()

      fireEvent.click(await screen.findByRole('button', { name: 'Entrar na fila de Clínico' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Fila fechada')
      expect(screen.queryByRole('heading', { name: 'Sua senha' })).not.toBeInTheDocument()
    })

    it('avisa quando o paciente já tem uma senha ativa no serviço', async () => {
      simularBackEnd({ entrada: { status: 409, corpo: { mensagem: 'Você já tem uma senha ativa neste serviço' } } })
      abrirComoPaciente()

      fireEvent.click(await screen.findByRole('button', { name: 'Entrar na fila de Clínico' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Você já tem uma senha ativa neste serviço')
    })

    it('avisa quando não há serviços disponíveis', async () => {
      simularBackEnd({ servicos: [] })
      abrirComoPaciente()

      expect(await screen.findByText('Nenhum serviço disponível hoje.')).toBeInTheDocument()
    })
  })

  describe('US07 - Ver minha posição', () => {
    // CT-US07-01 - Posição exibida
    // Dado que estou na fila / Quando abro a tela da fila
    // Então vejo minha senha, minha posição e quantas pessoas faltam
    it('CT-US07-01: mostra a senha, a posição e quantas pessoas estão na frente', async () => {
      const fetch = simularBackEnd({ senhas: [{ status: 200, corpo: [SENHA_CLINICO] }] })
      abrirComoPaciente()

      expect(await screen.findByRole('heading', { name: 'Sua senha' })).toBeInTheDocument()
      expect(screen.getByText('6')).toBeInTheDocument()
      expect(screen.getByText('3º')).toBeInTheDocument()
      expect(screen.getByText('2 pessoas na sua frente')).toBeInTheDocument()
      expect(screen.getByText(/Faça o check-in na recepção/)).toBeInTheDocument()

      // Já está na fila do Clínico: não dá para entrar de novo.
      const botao = await screen.findByRole('button', { name: 'Entrar na fila de Clínico' })
      expect(botao).toBeDisabled()
      expect(botao).toHaveTextContent('Na fila')

      const chamada = fetch.mock.calls.find(([url, opcoes]) => url === '/api/paciente/senhas' && !opcoes?.method)
      const cabecalhos = chamada?.[1]?.headers as Record<string, string>
      expect(cabecalhos.Authorization).toBe('Bearer token-paciente')
    })

    it('avisa quando o paciente é o próximo ou tem uma pessoa na frente', async () => {
      simularBackEnd({
        senhas: [{
          status: 200,
          corpo: [
            { ...SENHA_CLINICO, posicao: 1, pessoasAFrente: 0 },
            { ...SENHA_CLINICO, id: 10, numero: 2, servico: 'Odontologia', posicao: 2, pessoasAFrente: 1 },
          ],
        }],
      })
      abrirComoPaciente()

      expect(await screen.findByText('Você é o próximo da fila')).toBeInTheDocument()
      expect(screen.getByText('1 pessoa na sua frente')).toBeInTheDocument()
      expect(screen.getAllByRole('heading', { name: 'Sua senha' })).toHaveLength(2)
    })

    // US16 - Com histórico no dia, a estimativa aparece junto com a posição
    it('mostra "Estimativa: cerca de X min" quando há histórico', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [{ ...SENHA_CLINICO, estimativaMinutos: 30 }] }] })
      abrirComoPaciente()

      expect(await screen.findByText('Estimativa: cerca de 30 min')).toBeInTheDocument()
      expect(screen.getByText('2 pessoas na sua frente')).toBeInTheDocument()
      expect(screen.queryByText(/Estimativa indisponível/)).not.toBeInTheDocument()
    })

    // US16 - Sem histórico, o front avisa que não dá para estimar em vez de mostrar um número
    it('mostra "Estimativa indisponível no momento" quando não há histórico', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [{ ...SENHA_CLINICO, estimativaMinutos: null }] }] })
      abrirComoPaciente()

      expect(await screen.findByText('Estimativa indisponível no momento')).toBeInTheDocument()
      expect(screen.queryByText(/Estimativa: cerca de/)).not.toBeInTheDocument()
    })

    it('mostra "indisponível" também quando o campo não vem na resposta', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [SENHA_CLINICO] }] })
      abrirComoPaciente()

      expect(await screen.findByText('Estimativa indisponível no momento')).toBeInTheDocument()
    })

    it('não mostra 0 min para quem é o próximo da fila', async () => {
      simularBackEnd({
        senhas: [{ status: 200, corpo: [{ ...SENHA_CLINICO, posicao: 1, pessoasAFrente: 0, estimativaMinutos: 0 }] }],
      })
      abrirComoPaciente()

      expect(await screen.findByText('Estimativa: menos de 1 min')).toBeInTheDocument()
      expect(screen.queryByText(/cerca de 0 min/)).not.toBeInTheDocument()
    })

    it('mostra que o check-in já foi feito', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [{ ...SENHA_CLINICO, status: 'PRESENTE' }] }] })
      abrirComoPaciente()

      expect(await screen.findByText(/Check-in feito\. Aguarde ser chamado\./)).toBeInTheDocument()
    })

    // CT-US07-02 - Não estou na fila
    // Dado que não tenho senha ativa / Quando abro a tela da fila
    // Então vejo a opção "Entrar na fila"
    it('CT-US07-02: sem senha ativa, mostra a opção "Entrar na fila"', async () => {
      simularBackEnd()
      abrirComoPaciente()

      const botao = await screen.findByRole('button', { name: 'Entrar na fila de Clínico' })
      expect(botao).toHaveTextContent('Entrar na fila')
      expect(botao).toBeEnabled()
      expect(screen.queryByRole('heading', { name: 'Sua senha' })).not.toBeInTheDocument()
    })

    it('atualiza a posição quando o paciente pede', async () => {
      simularBackEnd({
        senhas: [
          { status: 200, corpo: [SENHA_CLINICO] },
          { status: 200, corpo: [{ ...SENHA_CLINICO, posicao: 2, pessoasAFrente: 1 }] },
        ],
      })
      abrirComoPaciente()

      expect(await screen.findByText('2 pessoas na sua frente')).toBeInTheDocument()
      fireEvent.click(screen.getByRole('button', { name: 'Atualizar posição' }))

      expect(await screen.findByText('1 pessoa na sua frente')).toBeInTheDocument()
      expect(screen.getByText('2º')).toBeInTheDocument()
    })

    it('se a posição não carregar, avisa e continua mostrando os serviços', async () => {
      simularBackEnd({ senhas: [{ status: 500, corpo: {} }] })
      abrirComoPaciente()

      expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível carregar a sua posição na fila')
      expect(await screen.findByText('Clínico')).toBeInTheDocument()
    })
  })

  describe('US08 - Cancelar minha senha', () => {
    it('CT-US08-01: cancela a senha depois de confirmar e a opção de entrar volta', async () => {
      const fetch = simularBackEnd({
        senhas: [
          { status: 200, corpo: [SENHA_CLINICO] },
          { status: 200, corpo: [] },
        ],
        cancelamento: { status: 200, corpo: { ...SENHA_CLINICO, status: 'CANCELADA' } },
      })
      abrirComoPaciente()

      fireEvent.click(await screen.findByRole('button', { name: 'Cancelar a senha de Clínico' }))
      expect(screen.getByText('Tem certeza? Você vai sair da fila de Clínico.')).toBeInTheDocument()
      fireEvent.click(screen.getByRole('button', { name: 'Sim, cancelar' }))

      expect(await screen.findByText('Sua senha de Clínico foi cancelada.')).toHaveAttribute('role', 'status')
      expect(screen.queryByRole('heading', { name: 'Sua senha' })).not.toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Entrar na fila de Clínico' })).toBeEnabled()

      // Confere o que foi enviado: a senha certa, com o token do paciente.
      const envio = fetch.mock.calls.find(([url]) => String(url).endsWith('/cancelar'))
      expect(envio?.[0]).toBe('/api/paciente/senhas/9/cancelar')
      expect(envio?.[1]?.method).toBe('POST')
      const cabecalhos = envio?.[1]?.headers as Record<string, string>
      expect(cabecalhos.Authorization).toBe('Bearer token-paciente')
    })

    it('não cancela se o paciente desistir na confirmação', async () => {
      const fetch = simularBackEnd({ senhas: [{ status: 200, corpo: [SENHA_CLINICO] }] })
      abrirComoPaciente()

      fireEvent.click(await screen.findByRole('button', { name: 'Cancelar a senha de Clínico' }))
      fireEvent.click(screen.getByRole('button', { name: 'Não, manter a senha' }))

      expect(screen.getByRole('heading', { name: 'Sua senha' })).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Cancelar a senha de Clínico' })).toBeInTheDocument()
      const envio = fetch.mock.calls.find(([url]) => String(url).endsWith('/cancelar'))
      expect(envio).toBeUndefined()
    })

    it('também pode cancelar depois do check-in', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [{ ...SENHA_CLINICO, status: 'PRESENTE' }] }] })
      abrirComoPaciente()

      expect(await screen.findByRole('button', { name: 'Cancelar a senha de Clínico' })).toBeInTheDocument()
    })

    it('CT-US08-02: o botão de cancelar não aparece quando o atendimento já começou', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [{ ...SENHA_CLINICO, status: 'EM_ATENDIMENTO' }] }] })
      abrirComoPaciente()

      expect(await screen.findByRole('heading', { name: 'Em atendimento' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Cancelar a senha de Clínico' })).not.toBeInTheDocument()
    })

    it('mostra o aviso do back-end quando o paciente foi chamado antes de confirmar', async () => {
      simularBackEnd({
        senhas: [
          { status: 200, corpo: [SENHA_CLINICO] },
          { status: 200, corpo: [] },
        ],
        cancelamento: { status: 409, corpo: { mensagem: 'Seu atendimento já começou' } },
      })
      abrirComoPaciente()

      fireEvent.click(await screen.findByRole('button', { name: 'Cancelar a senha de Clínico' }))
      fireEvent.click(screen.getByRole('button', { name: 'Sim, cancelar' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Seu atendimento já começou')
    })
  })

  describe('US13 - Você foi chamado', () => {
    const CHAMADA = { ...SENHA_CLINICO, status: 'CHAMADA', posicao: 0, pessoasAFrente: 0 }

    afterEach(() => {
      vi.useRealTimers()
    })

    // CT-US13-03 - Paciente vê que foi chamado
    // Dado que o profissional me chamou / Quando abro a minha área
    // Então vejo "Você foi chamado" com o serviço e o número da senha
    it('CT-US13-03: mostra "Você foi chamado" com o serviço e o número', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [CHAMADA] }] })
      abrirComoPaciente()

      const titulo = await screen.findByRole('heading', { name: 'Você foi chamado' })
      expect(titulo.closest('section')).toHaveTextContent('Clínico')
      expect(titulo.closest('section')).toHaveTextContent('6')
      expect(screen.queryByText('0º')).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Cancelar a senha de Clínico' })).not.toBeInTheDocument()
    })

    // CT-US13-04 - Paciente chamado não tira outra senha
    it('CT-US13-04: não deixa entrar de novo na fila do serviço em que foi chamado', async () => {
      simularBackEnd({ senhas: [{ status: 200, corpo: [CHAMADA] }] })
      abrirComoPaciente()

      await screen.findByRole('heading', { name: 'Você foi chamado' })

      expect(await screen.findByRole('button', { name: 'Entrar na fila de Clínico' })).toBeDisabled()
    })

    it('o aviso aparece sozinho, sem o paciente recarregar a tela', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      simularBackEnd({
        senhas: [
          { status: 200, corpo: [SENHA_CLINICO] },
          { status: 200, corpo: [CHAMADA] },
        ],
      })
      abrirComoPaciente()
      await screen.findByRole('heading', { name: 'Sua senha' })

      await act(() => vi.advanceTimersByTimeAsync(15000))

      expect(await screen.findByRole('heading', { name: 'Você foi chamado' })).toBeInTheDocument()
    })
  })

  describe('US17 - Fila em tempo real', () => {
    afterEach(() => {
      vi.useRealTimers()
    })

    /** Abre a tela com a senha do Clínico e espera o canal mandar a posição atual. */
    async function abrirComCanal(canal: CanalSimulado, senhas: RespostaSimulada[] = [{ status: 200, corpo: [SENHA_CLINICO] }]) {
      const fetch = simularBackEnd({ senhas, canais: [canal] })
      abrirComoPaciente()
      await screen.findByRole('heading', { name: 'Sua senha' })
      await act(async () => canal.enviar(SENHA_CLINICO))
      return fetch
    }

    it('abre o canal da senha com o token do paciente', async () => {
      const fetch = await abrirComCanal(criarCanal())

      const abertura = fetch.mock.calls.find(([url]) => url === '/api/paciente/senhas/9/eventos')
      expect(abertura).toBeDefined()
      expect(new Headers(abertura?.[1]?.headers).get('Authorization')).toBe('Bearer token-paciente')
    })

    // CT-US17-01 - Atualização automática
    // Dado que estou com a tela da fila aberta / Quando outro paciente é chamado
    // Então minha posição muda sem recarregar
    it('CT-US17-01: a posição muda sozinha quando chega pelo canal', async () => {
      const canal = criarCanal()
      await abrirComCanal(canal)
      expect(screen.getByText('2 pessoas na sua frente')).toBeInTheDocument()

      await act(async () => canal.enviar({ ...SENHA_CLINICO, posicao: 2, pessoasAFrente: 1 }))

      expect(await screen.findByText('1 pessoa na sua frente')).toBeInTheDocument()
      expect(screen.getByText('2º')).toBeInTheDocument()
    })

    // US16 - O evento do canal também leva a estimativa e ela muda junto com a posição
    it('a estimativa muda sozinha quando chega pelo canal', async () => {
      const canal = criarCanal()
      await abrirComCanal(canal)
      await act(async () => canal.enviar({ ...SENHA_CLINICO, estimativaMinutos: 20 }))
      expect(await screen.findByText('Estimativa: cerca de 20 min')).toBeInTheDocument()

      await act(async () => canal.enviar({ ...SENHA_CLINICO, posicao: 2, pessoasAFrente: 1, estimativaMinutos: 10 }))

      expect(await screen.findByText('Estimativa: cerca de 10 min')).toBeInTheDocument()
      expect(screen.queryByText('Estimativa: cerca de 20 min')).not.toBeInTheDocument()
    })

    it('o aviso "Você foi chamado" chega pelo canal', async () => {
      const canal = criarCanal()
      await abrirComCanal(canal)

      await act(async () => canal.enviar({ ...SENHA_CLINICO, status: 'CHAMADA', posicao: 0, pessoasAFrente: 0 }))

      expect(await screen.findByRole('heading', { name: 'Você foi chamado' })).toBeInTheDocument()
    })

    it('senha atendida sai da tela', async () => {
      const canal = criarCanal()
      await abrirComCanal(canal)

      await act(async () => canal.enviar({ ...SENHA_CLINICO, status: 'ATENDIDA', posicao: 0, pessoasAFrente: 0 }))

      expect(screen.queryByRole('heading', { name: 'Sua senha' })).not.toBeInTheDocument()
    })

    it('com o canal no ar, a tela não fica consultando a posição', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      const fetch = await abrirComCanal(criarCanal())

      await act(() => vi.advanceTimersByTimeAsync(30000))

      const consultas = fetch.mock.calls.filter(([url, opcoes]) => url === '/api/paciente/senhas' && !opcoes?.method)
      expect(consultas).toHaveLength(1)
    })

    // CT-US17-02 - Canal em tempo real cai
    // Dado que a conexão SSE caiu / Quando a fila muda
    // Então a tela passa a consultar a cada 15 segundos e mostra "Atualização mais lenta"
    it('CT-US17-02: com o canal fora, consulta a cada 15 s e avisa "Atualização mais lenta"', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      const canal = criarCanal()
      await abrirComCanal(canal, [
        { status: 200, corpo: [SENHA_CLINICO] },
        { status: 200, corpo: [{ ...SENHA_CLINICO, posicao: 1, pessoasAFrente: 0 }] },
      ])
      expect(screen.queryByText('Atualização mais lenta')).not.toBeInTheDocument()

      await act(async () => canal.cair())

      expect(await screen.findByText('Atualização mais lenta')).toBeInTheDocument()
      await act(() => vi.advanceTimersByTimeAsync(14000))
      expect(screen.queryByText('Você é o próximo da fila')).not.toBeInTheDocument()
      await act(() => vi.advanceTimersByTimeAsync(1000))
      expect(await screen.findByText('Você é o próximo da fila')).toBeInTheDocument()
    })

    // CT-US17-03 - Canal em tempo real mudo (SCRUM-200)
    // Dado que estou acompanhando a fila e o canal para de enviar dados, sem fechar a conexão
    // Quando passam 30 segundos sem nenhum evento nem heartbeat
    // Então a tela mostra "Atualização mais lenta", consulta a posição a cada 15 segundos e tenta reconectar
    it('CT-US17-03: com o canal mudo por 30 s, avisa, consulta a cada 15 s e mostra a chamada', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      const canal = criarCanal()
      const fetch = await abrirComCanal(canal, [
        { status: 200, corpo: [SENHA_CLINICO] },
        { status: 200, corpo: [{ ...SENHA_CLINICO, status: 'CHAMADA', posicao: 0, pessoasAFrente: 0 }] },
      ])

      // O canal continua aberto, mas não manda mais nada.
      await act(() => vi.advanceTimersByTimeAsync(29000))
      expect(screen.queryByText('Atualização mais lenta')).not.toBeInTheDocument()
      await act(() => vi.advanceTimersByTimeAsync(1000))
      expect(await screen.findByText('Atualização mais lenta')).toBeInTheDocument()

      // Tenta reconectar em 10 s e consulta a posição em 15 s.
      await act(() => vi.advanceTimersByTimeAsync(10000))
      const aberturas = fetch.mock.calls.filter(([url]) => url === '/api/paciente/senhas/9/eventos')
      expect(aberturas).toHaveLength(2)
      await act(() => vi.advanceTimersByTimeAsync(5000))
      expect(await screen.findByRole('heading', { name: 'Você foi chamado' })).toBeInTheDocument()
    })

    it('o heartbeat mantém o canal vivo, sem aviso e sem consulta', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      const canal = criarCanal()
      const fetch = await abrirComCanal(canal)

      // O back-end manda o heartbeat a cada 20 s.
      for (let passo = 0; passo < 3; passo++) {
        await act(() => vi.advanceTimersByTimeAsync(20000))
        await act(async () => canal.ping())
      }

      expect(screen.queryByText('Atualização mais lenta')).not.toBeInTheDocument()
      const consultas = fetch.mock.calls.filter(([url, opcoes]) => url === '/api/paciente/senhas' && !opcoes?.method)
      expect(consultas).toHaveLength(1)
    })

    // Revisão do PR: cada senha tem o seu canal, e um pode cair enquanto o outro segue no ar.
    it('com duas senhas, o canal que cai não para a consulta da senha dele', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      const ODONTOLOGIA = { ...SENHA_CLINICO, id: 10, numero: 2, servico: 'Odontologia' }
      const canalClinico = criarCanal()
      const canalOdontologia = criarCanal()
      simularBackEnd({
        senhas: [
          { status: 200, corpo: [SENHA_CLINICO, ODONTOLOGIA] },
          { status: 200, corpo: [{ ...SENHA_CLINICO, status: 'CHAMADA', posicao: 0, pessoasAFrente: 0 }, ODONTOLOGIA] },
        ],
        canais: [canalClinico, canalOdontologia],
      })
      abrirComoPaciente()
      await screen.findAllByRole('heading', { name: 'Sua senha' })
      await act(async () => {
        canalClinico.enviar(SENHA_CLINICO)
        canalOdontologia.enviar(ODONTOLOGIA)
      })

      // O canal do Clínico cai e o da Odontologia continua mandando eventos.
      await act(async () => canalClinico.cair())
      await act(async () => canalOdontologia.enviar({ ...ODONTOLOGIA, posicao: 2, pessoasAFrente: 1 }))
      await act(() => vi.advanceTimersByTimeAsync(15000))

      // A consulta periódica continuou e trouxe a chamada do Clínico.
      expect(await screen.findByRole('heading', { name: 'Você foi chamado' })).toBeInTheDocument()
    })

    it('a queda do canal de uma senha não derruba o canal da outra', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      const ODONTOLOGIA = { ...SENHA_CLINICO, id: 10, numero: 2, servico: 'Odontologia' }
      const canalClinico = criarCanal()
      const canalOdontologia = criarCanal()
      const fetch = simularBackEnd({
        senhas: [{ status: 200, corpo: [SENHA_CLINICO, ODONTOLOGIA] }],
        canais: [canalClinico, canalOdontologia, criarCanal()],
      })
      abrirComoPaciente()
      await screen.findAllByRole('heading', { name: 'Sua senha' })
      await act(async () => {
        canalClinico.enviar(SENHA_CLINICO)
        canalOdontologia.enviar(ODONTOLOGIA)
      })

      await act(async () => canalClinico.cair())
      await act(() => vi.advanceTimersByTimeAsync(10000))

      const aberturas = (id: number) => fetch.mock.calls.filter(([url]) => url === `/api/paciente/senhas/${id}/eventos`)
      expect(aberturas(9)).toHaveLength(2)
      expect(aberturas(10)).toHaveLength(1)
      await act(async () => canalOdontologia.enviar({ ...ODONTOLOGIA, posicao: 2, pessoasAFrente: 1 }))
      expect(await screen.findByText('1 pessoa na sua frente')).toBeInTheDocument()
    })

    it('reconecta sozinho em até 30 s quando a conexão volta, e o aviso some', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      const primeiro = criarCanal()
      const segundo = criarCanal()
      const fetch = simularBackEnd({ senhas: [{ status: 200, corpo: [SENHA_CLINICO] }], canais: [primeiro, segundo] })
      abrirComoPaciente()
      await screen.findByRole('heading', { name: 'Sua senha' })
      await act(async () => primeiro.enviar(SENHA_CLINICO))

      await act(async () => primeiro.cair())
      expect(await screen.findByText('Atualização mais lenta')).toBeInTheDocument()

      await act(() => vi.advanceTimersByTimeAsync(30000))
      const aberturas = fetch.mock.calls.filter(([url]) => url === '/api/paciente/senhas/9/eventos')
      expect(aberturas).toHaveLength(2)

      await act(async () => segundo.enviar({ ...SENHA_CLINICO, posicao: 2, pessoasAFrente: 1 }))
      expect(await screen.findByText('1 pessoa na sua frente')).toBeInTheDocument()
      expect(screen.queryByText('Atualização mais lenta')).not.toBeInTheDocument()
    })

    it('enquanto a conexão não volta, continua tentando reabrir o canal', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      // Sem canal: a rota /eventos responde JSON e cada tentativa falha.
      const fetch = simularBackEnd({ senhas: [{ status: 200, corpo: [SENHA_CLINICO] }] })
      abrirComoPaciente()
      expect(await screen.findByText('Atualização mais lenta')).toBeInTheDocument()

      // De 10 em 10 s, para a tela reabrir o canal a cada passo, como no navegador.
      for (let passo = 0; passo < 3; passo++) {
        await act(() => vi.advanceTimersByTimeAsync(10000))
      }

      const aberturas = fetch.mock.calls.filter(([url]) => url === '/api/paciente/senhas/9/eventos')
      expect(aberturas).toHaveLength(4)
      expect(screen.getByText('Atualização mais lenta')).toBeInTheDocument()
    })

    it('senha que saiu da fila não conta como queda do canal', async () => {
      const canal = criarCanal()
      simularBackEnd({
        senhas: [{
          status: 200,
          corpo: [SENHA_CLINICO, { ...SENHA_CLINICO, id: 10, numero: 2, servico: 'Odontologia' }],
        }],
        // A senha 10 reabre o canal depois que a 9 sai da lista: por isso o terceiro canal.
        canais: [canal, criarCanal(), criarCanal()],
      })
      abrirComoPaciente()
      await screen.findAllByRole('heading', { name: 'Sua senha' })

      await act(async () => {
        canal.enviar({ ...SENHA_CLINICO, status: 'ATENDIDA', posicao: 0, pessoasAFrente: 0 })
        canal.fechar()
      })

      expect(await screen.findAllByRole('heading', { name: 'Sua senha' })).toHaveLength(1)
      expect(screen.queryByText('Atualização mais lenta')).not.toBeInTheDocument()
    })
  })

  it('volta para o login quando a sessão expira', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async () => new Response('{}', { status: 401 }))
    abrirComoPaciente()

    expect(await screen.findByRole('heading', { name: 'Bem-vindo ao FilaSUS' })).toBeInTheDocument()
    expect(localStorage.getItem('filasus.token')).toBeNull()
  })

  it('outro perfil não abre a área do paciente', () => {
    localStorage.setItem('filasus.token', 'token-recepcionista')
    localStorage.setItem('filasus.perfil', 'RECEPCIONISTA')
    render(
      <MemoryRouter initialEntries={['/paciente']}>
        <App />
      </MemoryRouter>,
    )

    expect(screen.getByRole('heading', { name: 'Acesso não permitido' })).toBeInTheDocument()
  })
})
