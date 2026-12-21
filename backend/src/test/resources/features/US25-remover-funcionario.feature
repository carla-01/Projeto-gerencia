# language: pt
# SCRUM-220 · US25 Gestor remove funcionário (SCRUM-18) · endpoint da SCRUM-218
# Executado pelo Cucumber: CucumberTest (passos em br.uepb.filasus.bdd.RemoverFuncionarioSteps)
# A tela (botão "Remover" com confirmação) é testada em Funcionarios.test.tsx (SCRUM-219).
# Dados fictícios.

@us25
Funcionalidade: Gestor remove funcionário
  Como gestor
  Quero remover o acesso de recepcionistas e profissionais que saíram da UBS
  Para que só a equipe atual acesse os dados dos pacientes

  @smoke
  Cenário: CT-US25-01 - Remoção com sucesso
    Dado que sou o gestor da UBS e o profissional "Profissional US25" está ativo, com um atendimento no histórico
    Quando removo o profissional "Profissional US25" e confirmo
    Então ele perde o acesso ao sistema
    E ele sai da lista de usuários ativos
    E o histórico de atendimentos dele é mantido

  Cenário: CT-US25-02 - Remover o próprio acesso
    Dado que sou o gestor da UBS com o acesso ativo
    Quando tento remover o meu próprio usuário
    Então o gestor vê o aviso "Você não pode remover o seu próprio acesso"
    E nada é alterado no meu acesso
