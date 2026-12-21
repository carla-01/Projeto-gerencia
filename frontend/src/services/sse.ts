/**
 * Leitor de Server-Sent Events em cima do fetch (US17 - SCRUM-193).
 *
 * O EventSource do navegador não envia o header Authorization, e as rotas do FilaSUS pedem
 * o token JWT. Por isso o canal é aberto com o fetch do cliente da API (requisitar) e o
 * corpo da resposta é lido aqui, um evento por vez, no formato do SSE:
 *
 *   event:posicao
 *   data:{"id":9,"posicao":2}
 *
 * Linhas que começam com ":" são comentários (o heartbeat do back-end) e são ignoradas.
 * Mesmo assim, elas mostram que o canal está vivo: com tempoMaximoSemDados, a leitura falha
 * com CanalMudoError se nada chegar nesse tempo (SCRUM-200).
 */

/** O canal continua aberto, mas parou de mandar dados, nem o heartbeat (SCRUM-200). */
export class CanalMudoError extends Error {
  constructor() {
    super('O canal em tempo real ficou sem resposta.')
  }
}

/** Lê o próximo pedaço; sem prazo, espera o quanto for preciso. */
async function lerComPrazo(leitor: ReadableStreamDefaultReader<Uint8Array>,
  tempoMaximoSemDados: number | undefined): Promise<ReadableStreamReadResult<Uint8Array>> {
  if (tempoMaximoSemDados === undefined) {
    return leitor.read()
  }
  let relogio: ReturnType<typeof setTimeout> | undefined
  const silencio = new Promise<never>((_, rejeitar) => {
    relogio = setTimeout(() => rejeitar(new CanalMudoError()), tempoMaximoSemDados)
  })
  try {
    return await Promise.race([leitor.read(), silencio])
  } catch (e) {
    if (e instanceof CanalMudoError) {
      // Fecha a conexão parada; o erro sobe como uma queda do canal.
      leitor.cancel().catch(() => {})
    }
    throw e
  } finally {
    clearTimeout(relogio)
  }
}

/** Um evento recebido: o nome (campo event) e o texto do campo data. */
export type EventoSse = {
  nome: string
  dados: string
}

/** Junta as linhas de um bloco num evento. Bloco só com comentários não vira evento. */
function montarEvento(bloco: string): EventoSse | null {
  let nome = 'message'
  const dados: string[] = []
  for (const linha of bloco.split(/\r?\n/)) {
    if (linha === '' || linha.startsWith(':')) {
      continue
    }
    const separador = linha.indexOf(':')
    const campo = separador === -1 ? linha : linha.slice(0, separador)
    let valor = separador === -1 ? '' : linha.slice(separador + 1)
    if (valor.startsWith(' ')) {
      valor = valor.slice(1)
    }
    if (campo === 'event') {
      nome = valor
    } else if (campo === 'data') {
      dados.push(valor)
    }
  }
  if (dados.length === 0) {
    return null
  }
  return { nome, dados: dados.join('\n') }
}

/**
 * Lê o corpo da resposta até o servidor fechar o canal, chamando aoReceber a cada evento.
 * Termina normalmente quando o canal fecha; o erro de leitura (rede caiu) sobe para quem chamou.
 * Com tempoMaximoSemDados (em ms), falha com CanalMudoError se nada chegar nesse tempo.
 */
export async function lerEventos(corpo: ReadableStream<Uint8Array>, aoReceber: (evento: EventoSse) => void,
  tempoMaximoSemDados?: number): Promise<void> {
  const leitor = corpo.getReader()
  const decodificador = new TextDecoder()
  let pendente = ''

  for (;;) {
    const { done, value } = await lerComPrazo(leitor, tempoMaximoSemDados)
    if (done) {
      break
    }
    pendente += decodificador.decode(value, { stream: true })

    // Cada evento termina numa linha em branco; o resto fica esperando o próximo pedaço.
    let fim = pendente.search(/\r?\n\r?\n/)
    while (fim !== -1) {
      const bloco = pendente.slice(0, fim)
      pendente = pendente.slice(fim).replace(/^\r?\n\r?\n/, '')
      const evento = montarEvento(bloco)
      if (evento !== null) {
        aoReceber(evento)
      }
      fim = pendente.search(/\r?\n\r?\n/)
    }
  }
}
