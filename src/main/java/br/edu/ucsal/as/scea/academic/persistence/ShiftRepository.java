package br.edu.ucsal.as.scea.academic.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Persistence of {@link Shift}, the configurable list of shifts (RF012). */
public interface ShiftRepository extends JpaRepository<Shift, UUID> {

    boolean existsByNameIgnoreCase(String name);

    List<Shift> findAllByOrderByNameAsc();

    List<Shift> findByStatusOrderByNameAsc(RegistrationStatus status);
}
