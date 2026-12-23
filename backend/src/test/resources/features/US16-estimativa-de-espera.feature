# language: pt
# SCRUM-191 · US16 Estimativa de espera (SCRUM-50) · estimativa da SCRUM-189 e média da SCRUM-196
# Executado pelo Cucumber: CucumberTest (passos em br.uepb.filasus.bdd.EstimativaEsperaSteps)
# O relógio dos cenários fica parado às 09:00 no horário da UBS (CucumberSpringConfig).
# Aqui se confere o que a rota da posição devolve: a estimativa em minutos, ou vazia sem histórico.
# Os textos "Estimativa: cerca de X min" e "Estimativa indisponível no momento" são da tela e estão
# testados em EscolhaServico.test.tsx (SCRUM-190). Dados fictícios.

Funcionalidade: Estimativa de espera
  Como paciente
  Quero ver uma estimativa do tempo que falta para ser atendido
  Para planejar meu dia

  @smoke
  Cenário: CT-US16-01 - Estimativa exibida
    Dado que aguardo com a senha número 3 do serviço "Clínico"
    E há atendimentos finalizados hoje no serviço, de 10, 20 e 30 minutos
    Quando vejo a minha posição na fila
    Então a estimativa de espera é de 40 minutos
    E a estimativa vem da média de 20 minutos por atendimento vezes 2 pessoas na minha frente

  Cenário: CT-US16-02 - Sem histórico
    Dado que aguardo com a senha número 3 do serviço "Clínico"
    E ainda não houve atendimentos finalizados hoje no serviço
    Quando vejo a minha posição na fila
    Então não há estimativa de espera, para a tela mostrar que está indisponível
    E ainda vejo a minha posição 3 com 2 pessoas na minha frente
