import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { ErroAuditoria, LIMITE_DE_REGISTROS, consultarLog, listarUsuariosDoLog } from '../services/auditoria'
import type { AcaoAuditada, FiltroAuditoria, RegistroAuditoria, UsuarioDoLog } from '../services/auditoria'
import type { Perfil } from '../services/auth'
// Mesmo visual das outras telas do gestor.
import './ConfigurarFilas.css'
import './Funcionarios.css'
import './Auditoria.css'

const NOME_DA_ACAO: Record<AcaoAuditada, string> = {
  CONSULTAR: 'Consultou',
  CRIAR: 'Cadastrou',
  ALTERAR: 'Alterou',
  EXCLUIR: 'Excluiu',
  ANONIMIZAR: 'Anonimizou',
}

const NOME_DO_PAPEL: Record<Perfil, string> = {
  GESTOR: 'Gestor',
  RECEPCIONISTA: 'Recepcionista',
  PROFISSIONAL: 'Profissional de saúde',
  PACIENTE: 'Paciente',
}

// Data e hora sempre no fuso da UBS, qualquer que seja o do computador.
const FUSO_DA_UBS = 'America/Fortaleza'
const formatoData = new Intl.DateTimeFormat('pt-BR', {
  timeZone: FUSO_DA_UBS, day: '2-digit', month: '2-digit', year: 'numeric',
})
const formatoHora = new Intl.DateTimeFormat('pt-BR', {
  timeZone: FUSO_DA_UBS, hour: '2-digit', minute: '2-digit', second: '2-digit',
})

const SEM_FILTRO: FiltroAuditoria = { de: '', ate: '', usuarioId: '' }

function mensagemDe(erro: unknown): string {
  return erro instanceof ErroAuditoria ? erro.message : 'Não foi possível carregar o log agora. Tente de novo.'
}

/** Log de acessos aos dados de pacientes (US20 - SCRUM-213). Só consulta: nada aqui altera o log. */
export default function Auditoria() {
  const [campos, setCampos] = useState<FiltroAuditoria>(SEM_FILTRO)
  const [filtro, setFiltro] = useState<FiltroAuditoria>(SEM_FILTRO)
  const [usuarios, setUsuarios] = useState<UsuarioDoLog[]>([])
  const [registros, setRegistros] = useState<RegistroAuditoria[]>([])
  const [carregando, setCarregando] = useState(true)
  const [erro, setErro] = useState('')
  const [erroDoPeriodo, setErroDoPeriodo] = useState('')

  useEffect(() => {
    // Sem a lista de usuários, o filtro por data continua funcionando.
    listarUsuariosDoLog().then(setUsuarios).catch(() => setUsuarios([]))
  }, [])

  useEffect(() => {
    let ativo = true
    setCarregando(true)
    setErro('')
    consultarLog(filtro)
      .then((lista) => {
        if (ativo) {
          setRegistros(lista)
        }
      })
      .catch((falha) => {
        if (ativo) {
          setRegistros([])
          setErro(mensagemDe(falha))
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
  }, [filtro])

  function filtrar(evento: FormEvent) {
    evento.preventDefault()
    if (campos.de !== '' && campos.ate !== '' && campos.de > campos.ate) {
      setErroDoPeriodo('A data inicial precisa ser antes da data final.')
      return
    }
    setErroDoPeriodo('')
    setFiltro({ ...campos })
  }

  return (
    <div className="gestor-config gestor-funcionarios gestor-auditoria">
      <header className="gestor-config-cabecalho">
        <p className="gestor-config-rotulo">LGPD</p>
        <h1>Auditoria de acessos</h1>
        <p>Quem acessou ou alterou dados de pacientes. O log não pode ser editado nem apagado.</p>
      </header>

      <form className="gestor-config-form gestor-funcionarios-bloco" onSubmit={filtrar} noValidate>
        <div className="gestor-config-linha">
          <div className="gestor-config-campo">
            <label htmlFor="de">De</label>
            <input id="de" type="date" value={campos.de}
              onChange={(e) => setCampos({ ...campos, de: e.target.value })} />
          </div>
          <div className="gestor-config-campo">
            <label htmlFor="ate">Até</label>
            <input id="ate" type="date" value={campos.ate}
              onChange={(e) => setCampos({ ...campos, ate: e.target.value })} />
          </div>
          <div className="gestor-config-campo">
            <label htmlFor="usuarioId">Usuário</label>
            <select id="usuarioId" value={campos.usuarioId}
              onChange={(e) => setCampos({ ...campos, usuarioId: e.target.value })}>
              <option value="">Todos</option>
              {usuarios.map((usuario) => (
                <option key={usuario.id} value={usuario.id}>
                  {usuario.nome} ({NOME_DO_PAPEL[usuario.perfil]})
                </option>
              ))}
            </select>
          </div>
        </div>
        {erroDoPeriodo !== '' && (
          <p className="gestor-config-mensagem gestor-config-erro" role="alert">{erroDoPeriodo}</p>
        )}
        <button type="submit">Filtrar</button>
      </form>

      <section aria-labelledby="titulo-log">
        <h2 id="titulo-log" className="gestor-auditoria-titulo">Registros</h2>

        {carregando && <p className="gestor-funcionarios-vazio">Carregando...</p>}
        {erro !== '' && <p className="gestor-config-mensagem gestor-config-erro" role="alert">{erro}</p>}
        {!carregando && erro === '' && registros.length === 0 && (
          <p className="gestor-funcionarios-vazio">Nenhum registro encontrado.</p>
        )}

        {!carregando && registros.length > 0 && (
          <>
            <div className="gestor-funcionarios-tabela">
              <table>
                <thead>
                  <tr>
                    <th scope="col">Usuário</th>
                    <th scope="col">Data</th>
                    <th scope="col">Hora</th>
                    <th scope="col">Ação</th>
                    <th scope="col">Paciente</th>
                  </tr>
                </thead>
                <tbody>
                  {registros.map((registro) => (
                    <tr key={registro.id}>
                      <td>
                        {registro.usuario ?? `Usuário nº ${registro.usuarioId}`}
                        {registro.perfil && (
                          <span className="gestor-auditoria-papel">{NOME_DO_PAPEL[registro.perfil]}</span>
                        )}
                      </td>
                      <td>{formatoData.format(new Date(registro.ocorridoEm))}</td>
                      <td>{formatoHora.format(new Date(registro.ocorridoEm))}</td>
                      <td>{NOME_DA_ACAO[registro.acao]}</td>
                      <td>{registro.pacienteId === null ? '—' : `nº ${registro.pacienteId}`}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {registros.length >= LIMITE_DE_REGISTROS && (
              <p className="gestor-funcionarios-dica">
                Mostrando os {LIMITE_DE_REGISTROS} mais recentes. Filtre por data para ver os anteriores.
              </p>
            )}
          </>
        )}
      </section>
    </div>
  )
}
