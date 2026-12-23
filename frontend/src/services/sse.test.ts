import { afterEach, describe, expect, it, vi } from 'vitest'
import { CanalMudoError, lerEventos } from './sse'
import type { EventoSse } from './sse'

/** Leitor do canal SSE (US17 - SCRUM-193): o texto chega em pedaços, como pela rede. */

function corpoEmPedacos(pedacos: string[]): ReadableStream<Uint8Array> {
  const codificador = new TextEncoder()
  return new ReadableStream<Uint8Array>({
    start(controlador) {
      for (const pedaco of pedacos) {
        controlador.enqueue(codificador.encode(pedaco))
      }
      controlador.close()
    },
  })
}

async function ler(pedacos: string[]): Promise<EventoSse[]> {
  const eventos: EventoSse[] = []
  await lerEventos(corpoEmPedacos(pedacos), (evento) => eventos.push(evento))
  return eventos
}

describe('lerEventos', () => {
  it('lê o nome e os dados de cada evento', async () => {
    const eventos = await ler(['event:posicao\ndata:{"posicao":2}\n\nevent:posicao\ndata:{"posicao":1}\n\n'])

    expect(eventos).toEqual([
      { nome: 'posicao', dados: '{"posicao":2}' },
      { nome: 'posicao', dados: '{"posicao":1}' },
    ])
  })

  it('junta um evento que chega partido em vários pedaços', async () => {
    const eventos = await ler(['event:pos', 'icao\nda', 'ta:{"posicao":', '3}\n', '\n'])

    expect(eventos).toEqual([{ nome: 'posicao', dados: '{"posicao":3}' }])
  })

  it('ignora o heartbeat e aceita espaço depois dos dois-pontos', async () => {
    const eventos = await ler([':ping\n\n', 'event: posicao\r\ndata: {"posicao":1}\r\n\r\n'])

    expect(eventos).toEqual([{ nome: 'posicao', dados: '{"posicao":1}' }])
  })

  it('junta várias linhas de data com quebra de linha', async () => {
    const eventos = await ler(['data:linha 1\ndata:linha 2\n\n'])

    expect(eventos).toEqual([{ nome: 'message', dados: 'linha 1\nlinha 2' }])
  })

  it('não entrega evento incompleto quando o canal fecha no meio', async () => {
    const eventos = await ler(['event:posicao\ndata:{"posicao":1}'])

    expect(eventos).toEqual([])
  })
})

/** Canal mudo (SCRUM-200): a conexão fica aberta, mas nada chega. */
describe('lerEventos com tempo máximo sem dados', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  function canalAberto() {
    let controlador: ReadableStreamDefaultController<Uint8Array> | undefined
    const corpo = new ReadableStream<Uint8Array>({
      start(c) {
        controlador = c
      },
    })
    const enviar = (texto: string) => controlador?.enqueue(new TextEncoder().encode(texto))
    return { corpo, enviar }
  }

  it('falha com CanalMudoError quando nada chega no prazo', async () => {
    vi.useFakeTimers()
    const { corpo } = canalAberto()

    const leitura = lerEventos(corpo, () => {}, 30000)
    const resultado = expect(leitura).rejects.toBeInstanceOf(CanalMudoError)
    await vi.advanceTimersByTimeAsync(30000)

    await resultado
  })

  it('o heartbeat reinicia o prazo, e o silêncio depois dele derruba o canal', async () => {
    vi.useFakeTimers()
    const { corpo, enviar } = canalAberto()
    let falhou = false

    const leitura = lerEventos(corpo, () => {}, 30000).catch((e) => {
      falhou = e instanceof CanalMudoError
    })
    await vi.advanceTimersByTimeAsync(20000)
    enviar(':ping\n\n')
    await vi.advanceTimersByTimeAsync(20000)
    expect(falhou).toBe(false)

    await vi.advanceTimersByTimeAsync(10000)
    await leitura
    expect(falhou).toBe(true)
  })
})
