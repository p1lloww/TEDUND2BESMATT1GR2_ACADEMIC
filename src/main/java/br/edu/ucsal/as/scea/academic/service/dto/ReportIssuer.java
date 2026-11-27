package br.edu.ucsal.as.scea.academic.service.dto;

import java.util.UUID;

/**
 * Administrator who issued a report (RN010, D41).
 *
 * @param name full name of the professor of the account; {@code null} when the account has no
 *             professor, like the initial administrator (D15)
 * @param email login e-mail of the account, which every account has
 */
public record ReportIssuer(UUID accountId, String name, String email) {
}
