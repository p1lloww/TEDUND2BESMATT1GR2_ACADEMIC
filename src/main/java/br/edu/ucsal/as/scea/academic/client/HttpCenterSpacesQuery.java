package br.edu.ucsal.as.scea.academic.client;

import br.edu.ucsal.as.scea.academic.api.CenterSpacesQuery;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link CenterSpacesQuery} over HTTP (EST-04): the spaces-service tells whether the Academic Center still has active
 * spaces, which blocks its deactivation (D28). With the spaces-service off the air the answer is a 503, never a
 * guess that would let a CA with active spaces be deactivated.
 */
@Component
class HttpCenterSpacesQuery implements CenterSpacesQuery {

    private final SpacesClient spaces;

    HttpCenterSpacesQuery(SpacesClient spaces) {
        this.spaces = spaces;
    }

    @Override
    public boolean hasActiveSpaces(UUID centerId) {
        return spaces.activeSpacesOfCenter(centerId).hasActiveSpaces();
    }
}
