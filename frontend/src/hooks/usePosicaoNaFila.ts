import { useCallback, useEffect, useRef, useState } from 'react'
import { acompanharSenha, ErroFila, listarMinhasSenhas, saiuDaFila } from '../services/fila'
import type { PosicaoNaFila } from '../services/fila'

/**
 * De quanto em quanto tempo a tela confere a posição quando o canal em tempo real não está
 * no ar (US13). Com o canal aberto, a posição chega sozinha e a consulta para (US17).
 */
export const INTERVALO_DE_ATUALIZACAO = 10000

export type PosicaoNaFilaDoPaciente = {
  /** Senhas ativas de hoje, com a posição. Vazia quando o paciente não está em nenhuma fila. */
  senhas: PosicaoNaFila[]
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
 * senha estiver sem canal no ar (não abriu ou caiu), a tela confere todas de tempos em tempos,
 * como na US13, para nenhuma ficar desatualizada.
 *
 * aoFalhar recebe o erro da primeira busca e, nas atualizações automáticas, só a sessão
 * expirada: uma falha passageira não incomoda o paciente, porque a próxima busca tenta de novo.
 */
export function usePosicaoNaFila(aoFalhar: (erro: unknown) => void): PosicaoNaFilaDoPaciente {
  const [senhas, setSenhas] = useState<PosicaoNaFila[]>([])
  // Ids das senhas cujo canal está no ar: cada senha tem o seu canal, e um pode cair sozinho.
  const [comCanal, setComCanal] = useState<ReadonlySet<number>>(new Set())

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
    for (const id of idsAcompanhados.split(',').map(Number)) {
      acompanharSenha(id, (recebida) => {
        setComCanal((atual) => comId(atual, id))
        setSenhas((atuais) => aplicarEvento(atuais, recebida))
      }, controle.signal)
        .catch((e) => {
          if (controle.signal.aborted) {
            return
          }
          if (e instanceof ErroFila && e.tipo === 'sem-login') {
            aoFalharRef.current(e)
          }
        })
        .finally(() => {
          // Canal fechado ou caído: essa senha volta para a consulta periódica.
          if (!controle.signal.aborted) {
            setComCanal((atual) => semId(atual, id))
          }
        })
    }
    return () => {
      controle.abort()
      // Os canais reabrem; cada senha só sai da consulta quando o canal novo mandar a posição.
      setComCanal(new Set())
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

  return { senhas, atualizarPosicao }
}
