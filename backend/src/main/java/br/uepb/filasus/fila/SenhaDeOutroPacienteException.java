package br.uepb.filasus.fila;

/** O paciente tentou acompanhar em tempo real a senha de outro paciente (US-17 - SCRUM-192). */
public class SenhaDeOutroPacienteException extends RuntimeException {

    public SenhaDeOutroPacienteException() {
        super("Essa senha é de outro paciente");
    }
}
