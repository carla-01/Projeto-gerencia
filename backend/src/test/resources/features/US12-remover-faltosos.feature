# language: pt
# SCRUM-217 · US12 Remover faltosos (SCRUM-52) · endpoints das SCRUM-215 e SCRUM-216
# Executado pelo Cucumber: CucumberTest (passos em br.uepb.filasus.bdd.FaltaSteps; os passos do
# profissional e do paciente são os de ChamadaSteps, da US13).
# O relógio dos cenários fica parado às 09:00 no horário da UBS (CucumberSpringConfig).
# O botão "Registrar falta" é testado em PainelRecepcao.test.tsx (SCRUM-216). Dados fictícios.

Funcionalidade: Remover faltosos
  Como recepcionista
  Quero registrar a falta de quem foi chamado 3 vezes e não apareceu
  Para a fila andar e a falta entrar nos indicadores

  Contexto:
    Dado que o serviço "Clínico" funciona das 07:00 às 17:00 com limite de 40 senhas
    E que sou o profissional do setor "Clínico"
    E que há um paciente presente sem prioridade com a senha número 1
    E chamo o próximo paciente

  @smoke
  Cenário: CT-US12-01 - Falta registrada
    Dado que o profissional chamou a senha número 1 mais 2 vezes
    Quando a recepção registra a falta da senha número 1
    Então a situação da senha número 1 é "FALTOSO"
    E a senha número 1 não aparece na fila do dia da recepção
    E o paciente da senha número 1 não tem mais senha ativa

  Cenário: CT-US12-02 - Marcação indevida
    Dado que o profissional chamou a senha número 1 mais 1 vez
    Quando a recepção registra a falta da senha número 1
    Então a recepção recebe o aviso "A senha 001 foi chamada 2 vezes. A falta só pode ser marcada depois de 3 chamadas"
    E a situação da senha número 1 continua "CHAMADA"
    E a senha número 1 aparece na fila do dia da recepção
