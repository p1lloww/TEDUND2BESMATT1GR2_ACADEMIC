package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.api.AcademicApi;
import br.edu.ucsal.as.scea.academic.api.ProfessorSummary;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.UUID;

/** Implementation of {@link AcademicApi}. */
@Service
class AcademicApiImpl implements AcademicApi {

    private final AcademicCenterRepository centers;
    private final ProfessorRepository professors;
    private final AccountsApi accounts;

    AcademicApiImpl(AcademicCenterRepository centers, ProfessorRepository professors, AccountsApi accounts) {
        this.centers = centers;
        this.professors = professors;
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findCenterInstitutionId(UUID centerId) {
        return centers.findInstitutionIdById(centerId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isCenterActive(UUID centerId) {
        return centers.findById(centerId).map(AcademicCenter::isActive).orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findActiveAccountCenterId(UUID accountId) {
        return accounts.findProfessorId(accountId)
                .flatMap(professors::findById)
                .filter(Professor::isActive)
                .map(professor -> professor.getCenter().getId());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProfessorSummary> findActiveAccountProfessor(UUID accountId) {
        return accounts.findProfessorId(accountId)
                .flatMap(professors::findById)
                .filter(Professor::isActive)
                .map(AcademicApiImpl::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ProfessorSummary> findProfessors(Collection<UUID> professorIds) {
        if (professorIds.isEmpty()) {
            return Map.of();
        }
        return professors.findAllById(professorIds).stream()
                .map(AcademicApiImpl::summary)
                .collect(Collectors.toMap(ProfessorSummary::professorId, Function.identity()));
    }

    private static ProfessorSummary summary(Professor professor) {
        AcademicCenter center = professor.getCenter();
        return new ProfessorSummary(professor.getId(), professor.getFullName(), center.getId(), center.getName(),
                center.getInstitution().getId());
    }
}
