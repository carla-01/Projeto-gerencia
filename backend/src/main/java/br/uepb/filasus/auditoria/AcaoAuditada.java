package br.uepb.filasus.auditoria;

/** O que foi feito com os dados do paciente (US20). Os nomes são os do CHECK da tabela. */
public enum AcaoAuditada {
    CONSULTAR,
    CRIAR,
    ALTERAR,
    EXCLUIR,
    ANONIMIZAR
}
