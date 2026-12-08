# language: pt
# SCRUM-188 · US15 Registrar observação curta (SCRUM-49) · endpoints da SCRUM-186
# Executado pelo Cucumber: CucumberTest (passos em br.uepb.filasus.bdd.AtendimentoSteps)
# O relógio dos cenários fica parado às 09:00 no horário da UBS (CucumberSpringConfig).
# A caixa com o contador e o limite na tela é testada em PainelProfissional.test.tsx
# (SCRUM-187). Dados fictícios.

Funcionalidade: Registrar observação curta
  Como profissional de saúde
  Quero registrar uma observação curta ao finalizar o atendimento
  Para que a próxima consulta tenha contexto básico

  Contexto:
    Dado que o serviço "Clínico" funciona das 07:00 às 17:00 com limite de 40 senhas
    E que atendo no setor "Clínico"

  @smoke
  Cenário: CT-US15-01 - Observação salva
    Dado que estou finalizando o atendimento da senha número 1
    Quando escrevo 500 caracteres e salvo
    Então a observação fica no histórico do paciente
    E a observação é visível só para profissionais

  Cenário: CT-US15-02 - Texto longo
    Dado que estou escrevendo a observação do atendimento da senha número 1
    Quando passo de 500 caracteres e tento salvar
    Então o sistema impede e mostra o limite "A observação deve ter no máximo 500 caracteres"
    E a senha número 1 fica com a situação "EM_ATENDIMENTO"
