import { useCallback, useEffect, useRef, useState } from 'react'
import { ErroFila, listarMinhasSenhas } from '../services/fila'
import type { PosicaoNaFila } from '../services/fila'

/** De quanto em quanto tempo a tela confere se o paciente foi chamado (US13). */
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

/**
 * Posição do paciente na fila (US07 - SCRUM-140), reaproveitada pelas US16 e US17 (SCRUM-185).
 *
 * Busca as senhas ao abrir a tela e, enquanto há senha, confere de tempos em tempos para o
 * aviso de chamada aparecer sozinho (US13). A forma de atualizar fica toda aqui: a US17 troca a
 * consulta periódica pelo canal em tempo real sem mexer na tela, e a US16 recebe a estimativa
 * de espera pelo mesmo caminho.
 *
 * aoFalhar recebe o erro da primeira busca e, nas buscas automáticas, só a sessão expirada:
 * uma falha passageira não incomoda o paciente, porque a próxima busca tenta de novo.
 */
export function usePosicaoNaFila(aoFalhar: (erro: unknown) => void): PosicaoNaFilaDoPaciente {
  const [senhas, setSenhas] = useState<PosicaoNaFila[]>([])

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

  const temSenha = senhas.length > 0
  useEffect(() => {
    if (!temSenha) {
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
  }, [temSenha])

  const atualizarPosicao = useCallback(async () => {
    setSenhas(await listarMinhasSenhas())
  }, [])

  return { senhas, atualizarPosicao }
}
