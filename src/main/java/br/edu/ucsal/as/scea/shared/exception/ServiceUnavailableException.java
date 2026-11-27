package br.edu.ucsal.as.scea.shared.exception;

/**
 * Another service the operation needs cannot answer now (HTTP 503), so nothing was changed.
 *
 * <p>Examples: the identity-service is off the air, or its client is not wired yet (EST-02, EST-04).
 */
public class ServiceUnavailableException extends BusinessException {

    public ServiceUnavailableException(String message) {
        super(message);
    }
}
