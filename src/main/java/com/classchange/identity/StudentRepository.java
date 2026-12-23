package com.classchange.identity;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentRepository extends JpaRepository<Student, UUID> {

    java.util.Optional<Student> findByEmail(String email);
}
