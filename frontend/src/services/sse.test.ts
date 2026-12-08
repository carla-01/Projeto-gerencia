import { describe, expect, it } from 'vitest'
import { lerEventos } from './sse'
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
