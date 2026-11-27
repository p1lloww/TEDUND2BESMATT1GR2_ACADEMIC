package br.edu.ucsal.as.scea.academic.client;

import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * Whether an Academic Center still has active spaces, in the spaces-service (ESP-03). The contract is in the
 * docs/CONTRATOS_INTERNOS.md of TEDUND2BESMATT1GR2_ORCHESTRATOR: the service mirrors it.
 */
@HttpExchange("/internal/spaces")
interface SpacesClient {

    @GetExchange("/centers/{centerId}/active")
    ActiveSpaces activeSpacesOfCenter(@PathVariable UUID centerId);

    record ActiveSpaces(boolean hasActiveSpaces) {
    }
}
