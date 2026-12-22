import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  TAMANHO_MAXIMO_OBSERVACAO,
  consultarPendente,
  finalizarAtendimento,
  iniciarAtendimento,
} from '../services/atendimento'
import type { Atendimento, SenhaEmAndamento } from '../services/atendimento'
import { fazerLogout } from '../services/auth'
import { ErroChamada, chamarNovamente, chamarProximo } from '../services/chamada'
import type { SenhaChamada } from '../services/chamada'
import type { PrioridadeSenha } from '../services/checkIn'
import { CHAMADAS_PARA_FALTA } from '../services/recepcao'
import './PainelProfissional.css'

/** 7 vira "007", como no painel de senhas. */
function formatarNumero(numero: number): string {
  return String(numero).padStart(3, '0')
}

/** "2026-11-25T12:00:00Z" vira "09:00" no horário do navegador. */
function formatarHora(iso: string): string {
  return new Date(iso).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' })
}

/** Minutos entre o início e o fim, para mostrar o tempo de atendimento. */
function formatarDuracao(inicio: string, fim: string): string {
  const minutos = Math.round((new Date(fim).getTime() - new Date(inicio).getTime()) / 60000)
  if (minutos < 1) {
    return 'menos de 1 min'
  }
  return minutos + ' min'
}

function textoPrioridade(prioridade: PrioridadeSenha): string {
  if (prioridade === 'IDOSO') {
    return 'Idoso 60+'
  }
  if (prioridade === 'GESTANTE') {
    return 'Gestante'
  }
  if (prioridade === 'PCD') {
    return 'Pessoa com deficiência'
  }
  if (prioridade === 'URGENCIA') {
    return 'Urgência'
  }
  return ''
}

/** "2ª chamada de 3"; na 3ª, o pedido para a recepção registrar a falta (US12). */
function textoChamadas(chamadas: number): string {
  if (chamadas >= CHAMADAS_PARA_FALTA) {
    return 'Chamado ' + CHAMADAS_PARA_FALTA + ' vezes. Se o paciente não vier, peça à recepção para registrar a falta.'
  }
  return chamadas + 'ª chamada de ' + CHAMADAS_PARA_FALTA
}

function IconeChamada() {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <path d="M3 10v4h4l8 5V5l-8 5H3z" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinejoin="round" />
      <path d="M18.5 9a4 4 0 010 6" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" />
    </svg>
  )
}

type PropsCaixaObservacao = {
  valor: string
  desativada: boolean
  onMudar: (valor: string) => void
}

/**
 * Observação curta ao finalizar o atendimento (US15 - SCRUM-187), opcional.
 * O contador mostra quantos caracteres faltam; passando de 500, o aviso aparece e a tela
 * não deixa finalizar até o texto voltar ao limite.
 */
function CaixaObservacao({ valor, desativada, onMudar }: PropsCaixaObservacao) {
  const passou = valor.length > TAMANHO_MAXIMO_OBSERVACAO
  let classeContador = 'profissional-observacao-contador'
  if (passou) {
    classeContador += ' profissional-observacao-contador-erro'
  }
  return (
    <div className="profissional-observacao">
      <label htmlFor="observacao-atendimento">Observação (opcional)</label>
      <textarea
        id="observacao-atendimento"
        rows={3}
        value={valor}
        disabled={desativada}
        aria-invalid={passou}
        aria-describedby="observacao-contador"
        placeholder="Ex.: retorno em 30 dias"
        onChange={(evento) => onMudar(evento.target.value)}
      />
      <p id="observacao-contador" className={classeContador} aria-live="polite">
        {passou && 'A observação deve ter no máximo ' + TAMANHO_MAXIMO_OBSERVACAO + ' caracteres. '}
        {valor.length}/{TAMANHO_MAXIMO_OBSERVACAO} caracteres
      </p>
    </div>
  )
}

/**
 * Tela do profissional de saúde (US13 - SCRUM-164).
 *
 * "Chamar próximo" chama quem fez check-in no setor dele, pela ordem de prioridade (CT-US13-01).
 * Sem ninguém presente, aparece "Não há pacientes aguardando" (CT-US13-02).
 *
 * Com o paciente chamado, "Iniciar atendimento" e "Finalizar atendimento" gravam os horários
 * (US14 - SCRUM-168). Finalizar sem iniciar mostra "Inicie o atendimento antes de finalizar",
 * que vem do back-end (CT-US14-02). Enquanto o atendimento está em andamento, o próximo não é
 * chamado, para o atendimento aberto não sumir da tela.
 *
 * Ao abrir, em qualquer computador ou navegador, a tela pergunta ao back-end se há paciente
 * chamado ou em atendimento que o profissional ainda não finalizou e o mostra para ele iniciar ou
 * finalizar (SCRUM-178, CT-US14-03). Com esse paciente pendente, o back-end recusa o "Chamar
 * próximo" e a tela mostra o pedido para resolver o atendimento antes (CT-US14-04).
 *
 * Com o atendimento em andamento, aparece a caixa de observação curta, opcional, com até 500
 * caracteres (US15 - SCRUM-187). Finalizar sem escrever nada funciona como antes.
 *
 * Se o paciente chamado não aparece, "Chamar novamente" chama o mesmo paciente de novo, até 3
 * vezes, e a tela mostra qual chamada é (US12 - SCRUM-216). Depois da 3ª, o botão fica
 * desativado e a recepção pode registrar a falta.
 */
export default function PainelProfissional() {
  const navigate = useNavigate()
  const [senha, setSenha] = useState<SenhaChamada | null>(null)
  const [aviso, setAviso] = useState('')
  const [erro, setErro] = useState('')
  const [chamando, setChamando] = useState(false)
  const [atendimento, setAtendimento] = useState<Atendimento | null>(null)
  const [processando, setProcessando] = useState(false)
  const [observacao, setObservacao] = useState('')
  // Enquanto pergunta ao back-end se há paciente pendente (SCRUM-178).
  const [recuperando, setRecuperando] = useState(true)

  /** Mostra o paciente pendente que veio do back-end. */
  function mostrarPendente(pendente: SenhaEmAndamento) {
    setSenha(pendente.senha)
    setAtendimento(pendente.atendimento)
    setObservacao('')
  }

  useEffect(() => {
    // Evita mexer na tela se ela já foi fechada quando a resposta chegar.
    let ativa = true
    consultarPendente()
      .then((pendente) => {
        if (ativa && pendente !== null) {
          mostrarPendente(pendente)
        }
      })
      .catch((e: unknown) => {
        if (ativa) {
          tratarErro(e)
        }
      })
      .finally(() => {
        if (ativa) {
          setRecuperando(false)
        }
      })
    return () => {
      ativa = false
    }
    // Roda só ao abrir a tela: tratarErro e mostrarPendente usam o navigate e os setters, que não mudam.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [navigate])

  function tratarErro(e: unknown) {
    if (!(e instanceof ErroChamada)) {
      setErro('Algo deu errado. Tente de novo.')
      return
    }
    if (e.tipo === 'sem-login') {
      fazerLogout()
      navigate('/login', { replace: true })
      return
    }
    if (e.tipo === 'sem-permissao') {
      navigate('/acesso-negado', { replace: true })
      return
    }
    setErro(e.message)
  }

  async function chamar() {
    setErro('')
    setAviso('')
    setChamando(true)
    try {
      const resultado = await chamarProximo()
      if (resultado.senha !== null) {
        setSenha(resultado.senha)
        setAtendimento(null)
        setObservacao('')
      }
      // Com a fila vazia, o último chamado continua na tela.
      if (resultado.mensagem !== null) {
        setAviso(resultado.mensagem)
      }
    } catch (e) {
      tratarErro(e)
      if (e instanceof ErroChamada && e.tipo === 'aviso') {
        await atualizarPendente()
      }
    }
    setChamando(false)
  }

  /**
   * Depois de o back-end recusar o "Chamar próximo" (CT-US14-04), traz para a tela o paciente que
   * ficou pendente, caso ele tenha sido chamado em outra aba ou computador. Se esta consulta
   * falhar, fica valendo a mensagem da recusa.
   */
  async function atualizarPendente() {
    try {
      const pendente = await consultarPendente()
      if (pendente !== null) {
        mostrarPendente(pendente)
      }
    } catch {
      // A mensagem da recusa já está na tela.
    }
  }

  /** Chama de novo o paciente que não apareceu (US12 - SCRUM-216). */
  async function chamarDeNovo() {
    if (senha === null) {
      return
    }
    setErro('')
    setAviso('')
    setProcessando(true)
    try {
      const resultado = await chamarNovamente(senha.id)
      if (resultado.senha !== null) {
        setSenha(resultado.senha)
      }
      if (resultado.mensagem !== null) {
        setAviso(resultado.mensagem)
      }
    } catch (e) {
      tratarErro(e)
    }
    setProcessando(false)
  }

  async function mudarAtendimento(acao: (senhaId: number) => Promise<Atendimento>) {
    if (senha === null) {
      return
    }
    setErro('')
    setAviso('')
    setProcessando(true)
    try {
      const resultado = await acao(senha.id)
      setAtendimento(resultado)
      if (resultado.status === 'ATENDIDA') {
        setObservacao('')
      }
    } catch (e) {
      tratarErro(e)
    }
    setProcessando(false)
  }

  // Depois de iniciar ou finalizar, a situação que vale é a do atendimento.
  let situacao = ''
  if (senha !== null) {
    situacao = senha.status
  }
  if (atendimento !== null) {
    situacao = atendimento.status
  }
  const emAtendimento = situacao === 'EM_ATENDIMENTO'
  // Chamado e ainda sem iniciar: dá para chamar de novo (US12).
  const aguardandoPaciente = situacao === 'CHAMADA'
  let chamadas = 0
  if (senha !== null && senha.quantidadeChamadas !== undefined) {
    chamadas = senha.quantidadeChamadas
  }
  const chegouNoLimite = chamadas >= CHAMADAS_PARA_FALTA
  const observacaoPassouDoLimite = observacao.length > TAMANHO_MAXIMO_OBSERVACAO

  let textoBotao = 'Chamar próximo'
  if (chamando) {
    textoBotao = 'Chamando...'
  }

  return (
    <main className="profissional">
      <header className="profissional-cabecalho">
        <p>Atendimento</p>
        <h1>Profissional de saúde</h1>
      </header>

      <section className="profissional-cartao">
        <div className="profissional-topo">
          <div>
            <h2>Fila do meu setor</h2>
            <p>Chama quem já fez check-in, respeitando a prioridade legal.</p>
          </div>
          <button
            type="button"
            className="profissional-chamar"
            disabled={chamando || recuperando || emAtendimento}
            onClick={chamar}
          >
            <IconeChamada />
            {textoBotao}
          </button>
        </div>

        <div className="profissional-corpo" aria-live="polite">
          {erro !== '' && (
            <p className="profissional-erro" role="alert">
              {erro}
            </p>
          )}
          {aviso !== '' && (
            <p className="profissional-aviso" role="status">
              {aviso}
            </p>
          )}

          {senha === null && recuperando && (
            <p className="profissional-vazio">Recuperando o paciente chamado...</p>
          )}
          {senha === null && !recuperando && (
            <p className="profissional-vazio">Nenhum paciente chamado ainda.</p>
          )}

          {senha !== null && (
            // A key faz a animação repetir a cada paciente novo.
            <article key={senha.id} className="profissional-chamado">
              <p className="profissional-rotulo">Paciente chamado</p>
              <strong className="profissional-numero">{formatarNumero(senha.numero)}</strong>
              <h3>{senha.nomePaciente}</h3>
              <p className="profissional-detalhe">
                {senha.servico} · chamado às {formatarHora(senha.chamadaEm)}
              </p>
              {senha.prioridade !== 'NENHUMA' && (
                <span className="profissional-selo">{textoPrioridade(senha.prioridade)}</span>
              )}
              {aguardandoPaciente && chamadas > 0 && (
                <p className="profissional-chamadas" role="status">
                  {textoChamadas(chamadas)}
                </p>
              )}

              {atendimento !== null && atendimento.status === 'EM_ATENDIMENTO' && (
                <p className="profissional-situacao">
                  Em atendimento desde {formatarHora(atendimento.iniciadoEm)}
                </p>
              )}
              {atendimento !== null && atendimento.finalizadoEm !== null && (
                <p className="profissional-situacao profissional-situacao-fim" role="status">
                  Atendimento finalizado às {formatarHora(atendimento.finalizadoEm)} ·{' '}
                  {formatarDuracao(atendimento.iniciadoEm, atendimento.finalizadoEm)}. O paciente saiu da fila.
                </p>
              )}
              {atendimento !== null && atendimento.finalizadoEm !== null && atendimento.observacao && (
                <p className="profissional-observacao-registrada">
                  <strong>Observação:</strong> {atendimento.observacao}
                </p>
              )}

              {emAtendimento && (
                <CaixaObservacao valor={observacao} desativada={processando} onMudar={setObservacao} />
              )}

              {situacao !== 'ATENDIDA' && (
                <div className="profissional-acoes">
                  {aguardandoPaciente && (
                    <button
                      type="button"
                      className="profissional-novamente"
                      disabled={processando || chegouNoLimite}
                      onClick={chamarDeNovo}
                    >
                      Chamar novamente
                    </button>
                  )}
                  <button
                    type="button"
                    className="profissional-iniciar"
                    disabled={processando || emAtendimento}
                    onClick={() => mudarAtendimento(iniciarAtendimento)}
                  >
                    Iniciar atendimento
                  </button>
                  <button
                    type="button"
                    className="profissional-finalizar"
                    disabled={processando || observacaoPassouDoLimite}
                    onClick={() => mudarAtendimento((senhaId) => finalizarAtendimento(senhaId, observacao))}
                  >
                    Finalizar atendimento
                  </button>
                </div>
              )}
            </article>
          )}
        </div>
      </section>
    </main>
  )
}
