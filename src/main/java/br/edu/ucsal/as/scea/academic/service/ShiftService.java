package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.persistence.Shift;
import br.edu.ucsal.as.scea.academic.persistence.ShiftRepository;
import br.edu.ucsal.as.scea.academic.service.dto.CreateShiftRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ShiftResponse;
import br.edu.ucsal.as.scea.shared.audit.AuditEvent;
import br.edu.ucsal.as.scea.shared.audit.OperationType;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The configurable list of shifts offered by the courses (EST-03, RF012; Documento de Requisitos,
 * Section 6, item 6). The initial values come from a migration; the administrator adds new ones
 * and deactivates the ones no longer offered. Changes publish {@link AuditEvent} (RF021).
 */
@Service
public class ShiftService {

    private static final String SHIFT = "Shift";

    private final ShiftRepository shifts;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ShiftService(ShiftRepository shifts, ApplicationEventPublisher events, Clock clock) {
        this.shifts = shifts;
        this.events = events;
        this.clock = clock;
    }

    /** Lists the shifts ordered by name, optionally filtered by status (the course form uses ACTIVE). */
    @Transactional(readOnly = true)
    public List<ShiftResponse> search(RegistrationStatus status) {
        List<Shift> found = status == null ? shifts.findAllByOrderByNameAsc() : shifts.findByStatusOrderByNameAsc(status);
        return found.stream().map(ShiftService::response).toList();
    }

    /** Adds a shift to the list. The name is unique, ignoring case and surrounding spaces. */
    @Transactional
    public ShiftResponse create(UUID administratorId, CreateShiftRequest request) {
        String name = request.name().strip();
        if (shifts.existsByNameIgnoreCase(name)) {
            throw new ConflictException("name", "Já existe um turno com este nome.");
        }
        Shift shift = shifts.saveAndFlush(new Shift(name));
        publish(administratorId, OperationType.CREATE, shift.getId(), Map.of(), values(shift));
        return response(shift);
    }

    /** Deactivates a shift: new courses cannot offer it, the current ones keep it (RN008, D07). */
    @Transactional
    public ShiftResponse deactivate(UUID administratorId, UUID shiftId) {
        Shift shift = shifts.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Turno não encontrado."));
        Map<String, String> before = values(shift);
        shift.deactivate();
        publish(administratorId, OperationType.DEACTIVATE, shiftId, before, values(shift));
        return response(shift);
    }

    static ShiftResponse response(Shift shift) {
        return new ShiftResponse(shift.getId(), shift.getName(), shift.getStatus());
    }

    private void publish(UUID administratorId, OperationType type, UUID shiftId, Map<String, String> oldValues, Map<String, String> newValues) {
        events.publishEvent(new AuditEvent(administratorId, clock.instant(), type, SHIFT, shiftId, oldValues, newValues));
    }

    private static Map<String, String> values(Shift shift) {
        return Map.of("name", shift.getName(), "status", shift.getStatus().name());
    }
}
