import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import CartaoChamado from '../components/fila/CartaoChamado'
import CartaoSenha from '../components/fila/CartaoSenha'
import {
  IconeAlerta,
  IconeAtualizar,
  IconeCheck,
  IconeCruz,
  IconeEstetoscopio,
  IconeSair,
} from '../components/Icones'
import { usePosicaoNaFila } from '../hooks/usePosicaoNaFila'
import { fazerLogout } from '../services/auth'
import { ErroFila, cancelarSenha, entrarNaFila, foiChamado, listarServicos } from '../services/fila'
import type { PosicaoNaFila, ServicoDisponivel } from '../services/fila'
import './EscolhaServico.css'

/**
 * Área do paciente: escolha de serviço (US06 - SCRUM-137), posição na fila (US07 - SCRUM-140)
 * e cancelamento da senha (US08 - SCRUM-129).
 *
 * O paciente vê a senha que já tem, a posição e quantas pessoas estão na frente. Sem senha
 * ativa, vê os serviços da UBS e entra na fila do escolhido. Fila fechada (fora do horário
 * ou sem senhas) não deixa entrar.
 *
 * Quando o profissional chama, o cartão da senha vira o aviso "Você foi chamado"
 * (US13 - SCRUM-165). Enquanto há senha, a tela confere a situação sozinha.
 */
export default function EscolhaServico() {
  const navigate = useNavigate()
  const [servicos, setServicos] = useState<ServicoDisponivel[]>([])
  const [carregando, setCarregando] = useState(true)
  const [erro, setErro] = useState('')
  const [entrandoEm, setEntrandoEm] = useState<number | null>(null)
  const [aviso, setAviso] = useState('')
  const [atualizando, setAtualizando] = useState(false)
  const [confirmandoCancelamento, setConfirmandoCancelamento] = useState<number | null>(null)
  const [cancelandoId, setCancelandoId] = useState<number | null>(null)

  useEffect(() => {
    let ativo = true
    listarServicos()
      .then((lista) => {
        if (ativo) {
          setServicos(lista)
        }
      })
      .catch((e) => {
        if (ativo) {
          tratarErro(e)
        }
      })
      .finally(() => {
        if (ativo) {
          setCarregando(false)
        }
      })
    return () => {
      ativo = false
    }
    // tratarErro só usa o navigate, que não muda.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // A posição na fila vem separada dos serviços: se ela falhar, a lista de serviços continua
  // aparecendo. Com senha ativa, o hook confere a situação sozinho (US13).
  const { senhas, atualizacaoLenta, atualizarPosicao } = usePosicaoNaFila(tratarErro)

  function tratarErro(e: unknown) {
    if (!(e instanceof ErroFila)) {
      setErro('Não foi possível entrar na fila agora. Tente de novo.')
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

  async function entrar(servico: ServicoDisponivel) {
    setErro('')
    setAviso('')
    setEntrandoEm(servico.id)
    try {
      const senha = await entrarNaFila(servico.id)
      setAviso('Você entrou na fila de ' + senha.servico + '.')
      // Busca de novo para mostrar a posição da senha nova.
      await atualizarPosicao()
    } catch (e) {
      tratarErro(e)
    }
    setEntrandoEm(null)
  }

  /** Cancela a senha depois da confirmação. A fila anda e a opção de entrar volta (US08). */
  async function cancelar(senha: PosicaoNaFila) {
    setErro('')
    setAviso('')
    setCancelandoId(senha.id)
    try {
      await cancelarSenha(senha.id)
      setAviso('Sua senha de ' + senha.servico + ' foi cancelada.')
    } catch (e) {
      tratarErro(e)
    }
    // Busca de novo nos dois casos: a senha cancelada some e, se o paciente já foi chamado, a tela se ajusta.
    try {
      await atualizarPosicao()
    } catch (e) {
      tratarErro(e)
    }
    setCancelandoId(null)
    setConfirmandoCancelamento(null)
  }

  async function atualizar() {
    setErro('')
    setAtualizando(true)
    try {
      await atualizarPosicao()
    } catch (e) {
      tratarErro(e)
    }
    setAtualizando(false)
  }

  function sair() {
    fazerLogout()
    navigate('/login', { replace: true })
  }

  let subtitulo = 'Escolha o serviço e entre na fila pelo celular.'
  if (senhas.length > 0) {
    subtitulo = 'Acompanhe sua vez de onde estiver.'
  }

  return (
    <div className="fila-pagina">
      <header className="fila-topo">
        <div className="fila-topo-conteudo">
          <div className="fila-marca">
            <span className="fila-marca-logo">
              <IconeCruz className="fila-marca-cruz" />
            </span>
            <span>
              <span className="fila-marca-nome">FilaSUS</span>
              <span className="fila-marca-unidade">Unidade Básica de Saúde</span>
            </span>
          </div>
          <button type="button" className="fila-sair" onClick={sair}>
            <IconeSair className="fila-sair-icone" />
            Sair
          </button>
        </div>
      </header>

      <main className="fila">
        <header className="fila-cabecalho">
          <h1>Área do paciente</h1>
          <p>{subtitulo}</p>
        </header>

        {aviso !== '' && (
          <p className="fila-aviso" role="status">
            <IconeCheck className="fila-icone-alerta" />
            {aviso}
          </p>
        )}

        {erro !== '' && (
          <div className="fila-alerta" role="alert">
            <IconeAlerta className="fila-icone-alerta" />
            {erro}
          </div>
        )}

        {senhas.length > 0 && (
          <div className="fila-minhas-senhas">
            {/* Canal em tempo real fora do ar (US17, Cenário 2): a posição vem a cada 15 s. */}
            {atualizacaoLenta && (
              <p className="fila-atualizacao-lenta" role="status">
                Atualização mais lenta
              </p>
            )}
            {senhas.map((senha) => {
              if (foiChamado(senha.status)) {
                return <CartaoChamado key={senha.id} senha={senha} />
              }
              return (
                <CartaoSenha
                  key={senha.id}
                  senha={senha}
                  confirmando={confirmandoCancelamento === senha.id}
                  cancelando={cancelandoId === senha.id}
                  onPedirCancelamento={() => setConfirmandoCancelamento(senha.id)}
                  onConfirmarCancelamento={() => cancelar(senha)}
                  onDesistir={() => setConfirmandoCancelamento(null)}
                />
              )
            })}
            <button type="button" className="fila-botao-principal" disabled={atualizando} onClick={atualizar}>
              <IconeAtualizar className="fila-botao-icone" />
              {atualizando ? 'Atualizando...' : 'Atualizar posição'}
            </button>
          </div>
        )}

        <section className="fila-servicos" aria-labelledby="titulo-servicos" aria-busy={carregando}>
          <h2 id="titulo-servicos" className="fila-secao-titulo">Serviços de hoje</h2>

          {carregando && <p className="fila-detalhe">Carregando serviços...</p>}

          {!carregando && servicos.length === 0 && erro === '' && (
            <p className="fila-detalhe">Nenhum serviço disponível hoje.</p>
          )}

          <ul className="fila-lista">
            {servicos.map((servico) => {
              // O nome do serviço é único (US09), então dá para comparar pela senha.
              const jaEstaNaFila = senhas.some((senha) => senha.servico === servico.nome)
              let textoBotao = 'Entrar na fila'
              if (jaEstaNaFila) {
                textoBotao = 'Na fila'
              } else if (!servico.aberta) {
                textoBotao = 'Indisponível'
              } else if (entrandoEm === servico.id) {
                textoBotao = 'Entrando...'
              }
              let classeServico = 'fila-servico'
              if (!servico.aberta) {
                classeServico = 'fila-servico fila-servico-fechado'
              }
              return (
                <li key={servico.id} className={classeServico}>
                  <span className="fila-servico-icone">
                    {icone(servico.nome)}
                  </span>
                  <div className="fila-servico-texto">
                    <p className="fila-servico-nome">{servico.nome}</p>
                    {servico.aberta && <span className="fila-situacao">Fila aberta</span>}
                    {!servico.aberta && <span className="fila-situacao">Fila fechada</span>}
                  </div>
                  <button
                    type="button"
                    className="fila-botao"
                    disabled={!servico.aberta || jaEstaNaFila || entrandoEm !== null}
                    aria-label={'Entrar na fila de ' + servico.nome}
                    onClick={() => entrar(servico)}
                  >
                    {textoBotao}
                  </button>
                </li>
              )
            })}
          </ul>
        </section>
      </main>
    </div>
  )
}

/** Ícone do serviço pelo nome: estetoscópio para a clínica, cruz da saúde para os demais. */
function icone(nome: string) {
  if (nome.toLowerCase().startsWith('clínic') || nome.toLowerCase().startsWith('clinic')) {
    return <IconeEstetoscopio className="fila-servico-svg" />
  }
  return <IconeCruz className="fila-servico-svg" />
}
