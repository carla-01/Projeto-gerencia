# language: pt
# SCRUM-195 · US17 Fila em tempo real (SCRUM-51) · canal SSE da SCRUM-192
# Executado pelo Cucumber: CucumberTest (passos em br.uepb.filasus.bdd.FilaTempoRealSteps)
# O relógio dos cenários fica parado às 09:00 no horário da UBS (CucumberSpringConfig).
# A tela é testada em EscolhaServico.test.tsx: a posição pelo canal (SCRUM-193) e a consulta a
# cada 15 s com o aviso "Atualização mais lenta" quando o canal cai (SCRUM-194). Dados fictícios.

Funcionalidade: Fila em tempo real
  Como paciente
  Quero que minha posição na fila atualize sozinha
  Para não precisar recarregar a tela

  Contexto:
    Dado que estou com a tela da fila aberta com a senha número 3 do serviço "Clínico"
    E o canal em tempo real me mostra na posição 3 com 2 pessoas na minha frente

  @smoke
  Cenário: CT-US17-01 - Atualização automática
    Quando o profissional chama outro paciente
    Então o canal em tempo real me mostra na posição 2 com 1 pessoa na minha frente

  Cenário: CT-US17-02 - Canal em tempo real cai
    Dado que a conexão em tempo real caiu
    Quando o profissional chama outro paciente
    Então o canal caído não recebe a posição nova
    E a consulta da minha fila mostra a posição 2 com 1 pessoa na minha frente
