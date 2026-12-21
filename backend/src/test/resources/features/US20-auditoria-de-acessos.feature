# language: pt
# SCRUM-214 · US20 Auditoria de acessos (SCRUM-53)
# Executado pelo Cucumber: CucumberTest (passos em br.uepb.filasus.bdd.AuditoriaSteps)

@us20
Funcionalidade: Auditoria de acessos
  Como gestor
  Quero consultar quem acessou ou alterou dados de pacientes
  Para que a UBS cumpra a LGPD

  @smoke
  Cenário: CT-US20-01 - Consulta ao log
    Dado que houve acessos a dados pessoais de um paciente
    Quando o gestor filtra o log por data e usuário
    Então ele vê o usuário, a data, a hora e a ação de cada registro

  Cenário: CT-US20-02 - Tentativa de alterar log
    Dado que houve acessos a dados pessoais de um paciente
    Quando qualquer usuário tenta editar ou apagar um registro do log
    Então a ação não existe no sistema
    E o registro continua como estava
