import { useCallback, useEffect, useRef, useState } from 'react'
import { acompanharSenha, ErroFila, listarMinhasSenhas, saiuDaFila } from '../services/fila'
import type { PosicaoNaFila } from '../services/fila'

/**
 * De quanto em quanto tempo a tela confere a posição quando o canal em tempo real não está
 * no ar (US17, Cenário 2 - SCRUM-194). Com o canal aberto, a posição chega sozinha e a
 * consulta para.
 */
export const INTERVALO_DE_ATUALIZACAO = 15000

/**
 * Espera entre uma queda do canal e a nova tentativa de abrir. Enquanto a rede não volta, tenta
 * de novo nesse ritmo; quando volta, reconecta em até esse tempo (meta de 30 s da SCRUM-194).
 */
export const TEMPO_PARA_RECONECTAR = 10000

export type PosicaoNaFilaDoPaciente = {
  /** Senhas ativas de hoje, com a posição. Vazia quando o paciente não está em nenhuma fila. */
  senhas: PosicaoNaFila[]
  /** true quando algum canal caiu e a posição está vindo pela consulta a cada 15 s (SCRUM-194). */
  atualizacaoLenta: boolean
  /**
   * Busca a posição de novo (depois de entrar na fila, cancelar ou no botão "Atualizar").
   * Se der errado, lança o erro para a tela tratar.
   */
  atualizarPosicao: () => Promise<void>
}

/** Troca a senha que chegou pelo canal; se ela saiu da fila, tira da lista. */
function aplicarEvento(senhas: PosicaoNaFila[], recebida: PosicaoNaFila): PosicaoNaFila[] {
  if (saiuDaFila(recebida.status)) {
    return senhas.filter((senha) => senha.id !== recebida.id)
  }
  return senhas.map((senha) => (senha.id === recebida.id ? recebida : senha))
}

/** Devolve o mesmo conjunto quando nada muda, para não renderizar a tela à toa. */
function comId(ids: ReadonlySet<number>, id: number): ReadonlySet<number> {
  return ids.has(id) ? ids : new Set(ids).add(id)
}

function semId(ids: ReadonlySet<number>, id: number): ReadonlySet<number> {
  if (!ids.has(id)) {
    return ids
  }
  const novos = new Set(ids)
  novos.delete(id)
  return novos
}

/**
 * Posição do paciente na fila (US07 - SCRUM-140), reaproveitada pelas US16 e US17 (SCRUM-185).
 *
 * Busca as senhas ao abrir a tela e abre um canal em tempo real (SSE) para cada uma (US17 -
 * SCRUM-193): a posição e o aviso de chamada chegam sozinhos, sem recarregar. Enquanto alguma
 * senha estiver sem canal no ar (não abriu ou caiu), a tela confere todas a cada 15 s.
 *
 * Se o canal de uma senha cai (SCRUM-194), a tela avisa "Atualização mais lenta" e tenta reabrir
 * só esse canal a cada 10 s; os canais das outras senhas seguem no ar. O aviso some quando o
 * canal novo manda a posição.
 *
 * aoFalhar recebe o erro da primeira busca e, nas atualizações automáticas, só a sessão
 * expirada: uma falha passageira não incomoda o paciente, porque a próxima busca tenta de novo.
 */
export function usePosicaoNaFila(aoFalhar: (erro: unknown) => void): PosicaoNaFilaDoPaciente {
  const [senhas, setSenhas] = useState<PosicaoNaFila[]>([])
  // Ids das senhas cujo canal está no ar: cada senha tem o seu canal, e um pode cair sozinho.
  const [comCanal, setComCanal] = useState<ReadonlySet<number>>(new Set())
  // Ids das senhas cujo canal caiu e ainda não voltou.
  const [canalCaido, setCanalCaido] = useState<ReadonlySet<number>>(new Set())

  // Guarda a função mais recente sem reiniciar a busca a cada renderização da tela.
  const aoFalharRef = useRef(aoFalhar)
  useEffect(() => {
    aoFalharRef.current = aoFalhar
  })

  useEffect(() => {
    let ativo = true
    listarMinhasSenhas()
      .then((lista) => {
        if (ativo) {
          setSenhas(lista)
        }
      })
      .catch((e) => {
        if (ativo) {
          aoFalharRef.current(e)
        }
      })
    return () => {
      ativo = false
    }
  }, [])

  // Os canais só reabrem quando muda o conjunto de senhas, e não a cada posição nova.
  const idsAcompanhados = senhas.map((senha) => senha.id).join(',')
  useEffect(() => {
    if (idsAcompanhados === '') {
      return
    }
    const controle = new AbortController()
    const reconexoes = new Set<ReturnType<typeof setTimeout>>()

    function abrirCanal(id: number) {
      let falhou = false
      // A senha saiu da fila: o back-end fecha o canal dela, e isso não é queda.
      let encerrada = false
      acompanharSenha(id, (recebida) => {
        encerrada = saiuDaFila(recebida.status)
        setComCanal((atual) => comId(atual, id))
        setCanalCaido((atual) => semId(atual, id))
        setSenhas((atuais) => aplicarEvento(atuais, recebida))
      }, controle.signal)
        .catch((e) => {
          falhou = true
          if (!controle.signal.aborted && e instanceof ErroFila && e.tipo === 'sem-login') {
            aoFalharRef.current(e)
          }
        })
        .finally(() => {
          if (controle.signal.aborted || encerrada) {
            return
          }
          // Canal parado: essa senha volta para a consulta periódica até o canal reabrir.
          setComCanal((atual) => semId(atual, id))
          if (!falhou) {
            // O back-end fechou um canal antigo (tempo máximo): reabre na hora.
            abrirCanal(id)
            return
          }
          setCanalCaido((atual) => comId(atual, id))
          const reconexao = setTimeout(() => {
            reconexoes.delete(reconexao)
            abrirCanal(id)
          }, TEMPO_PARA_RECONECTAR)
          reconexoes.add(reconexao)
        })
    }

    for (const id of idsAcompanhados.split(',').map(Number)) {
      abrirCanal(id)
    }
    return () => {
      controle.abort()
      reconexoes.forEach(clearTimeout)
      // Os canais reabrem; cada senha só sai da consulta quando o canal novo mandar a posição.
      setComCanal(new Set())
      setCanalCaido(new Set())
    }
  }, [idsAcompanhados])

  const temSenha = senhas.length > 0
  const todasComCanal = senhas.every((senha) => comCanal.has(senha.id))
  useEffect(() => {
    if (!temSenha || todasComCanal) {
      return
    }
    const relogio = setInterval(() => {
      listarMinhasSenhas()
        .then(setSenhas)
        .catch((e) => {
          if (e instanceof ErroFila && e.tipo === 'sem-login') {
            aoFalharRef.current(e)
          }
        })
    }, INTERVALO_DE_ATUALIZACAO)
    return () => clearInterval(relogio)
  }, [temSenha, todasComCanal])

  const atualizarPosicao = useCallback(async () => {
    setSenhas(await listarMinhasSenhas())
  }, [])

  return { senhas, atualizacaoLenta: canalCaido.size > 0 && temSenha, atualizarPosicao }
}
