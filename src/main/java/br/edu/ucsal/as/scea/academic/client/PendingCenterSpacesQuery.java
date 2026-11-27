package br.edu.ucsal.as.scea.academic.client;

import br.edu.ucsal.as.scea.academic.api.CenterSpacesQuery;
import br.edu.ucsal.as.scea.shared.exception.ServiceUnavailableException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link CenterSpacesQuery} while the client of the spaces-service does not exist (EST-02 → EST-04, D52).
 *
 * <p>Refuses with 503 instead of answering {@code false}: without knowing the spaces, deactivating
 * the Academic Center could leave an active space in an inactive CA, which D28 forbids.
 */
@Component
class PendingCenterSpacesQuery implements CenterSpacesQuery {

    static final String UNAVAILABLE =
            "O serviço de espaços está indisponível; não é possível verificar os espaços ativos do centro acadêmico. "
                    + "Tente novamente mais tarde.";

    @Override
    public boolean hasActiveSpaces(UUID centerId) {
        throw new ServiceUnavailableException(UNAVAILABLE);
    }
}
