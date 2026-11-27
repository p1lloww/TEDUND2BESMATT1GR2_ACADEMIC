package br.edu.ucsal.as.scea.academic.service.dto;

import java.util.UUID;

/**
 * Result of the registration of a professor (RF015, D25). No password: the professor defines it
 * through the invitation sent to the contact e-mail after the commit (RN026, RN029).
 *
 * @param accountId access account created with the registration (D15)
 * @param invitationSentTo e-mail that receives the invitation, for the confirmation message
 * @param emailSent whether the SMTP server accepted the invitation. {@code false} does not undo the
 *     registration: the administrator resends the invitation (RN029, IDA-11, RF049)
 */
public record CreatedProfessorResponse(
        ProfessorResponse professor,
        UUID accountId,
        String invitationSentTo,
        boolean emailSent) {
}
