package br.edu.ucsal.as.scea.academic.service.dto;

/**
 * A professor just edited and the e-mail it had (EST-05): the saga ORQ-03 changes the login when the e-mail
 * changed, and restores {@code previousEmail} on the professor if the account refuses the new one.
 */
public record UpdatedProfessorResponse(ProfessorResponse professor, String previousEmail) {
}
