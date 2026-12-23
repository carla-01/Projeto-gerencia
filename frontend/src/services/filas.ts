import { lerCorpoDeErro, requisitar } from './api'

export type DadosConfiguracaoFila = {
  servico: string
  horaInicio: string
  horaFim: string
  limiteSenhas: number
}

const URL_CONFIGURACAO = '/api/gestor/servicos'

/** Cria o serviço com horário de funcionamento e limite diário, usando a sessão atual do gestor. */
export async function salvarConfiguracaoFila(dados: DadosConfiguracaoFila): Promise<void> {
  const resposta = await requisitar(URL_CONFIGURACAO, {
    metodo: 'POST',
    // Nomes do ServicoRequest do back-end (SCRUM-131 e SCRUM-132).
    corpo: {
      nome: dados.servico,
      horarioAbertura: dados.horaInicio,
      horarioFechamento: dados.horaFim,
      limiteSenhasDia: dados.limiteSenhas,
    },
  })

  if (resposta.ok) {
    return
  }
  if (resposta.status === 400 || resposta.status === 409) {
    // O back-end explica o erro, por exemplo "Horário inválido" ou "Serviço já cadastrado".
    const erro = await lerCorpoDeErro(resposta)
    if (erro !== null) {
      throw new Error(erro.mensagem)
    }
  }
  throw new Error('Não foi possível salvar a configuração agora. Tente de novo.')
}
