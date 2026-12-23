package com.classchange.scheduling;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TermRepository extends JpaRepository<Term, UUID> {

    java.util.Optional<Term> findByName(String name);
}
