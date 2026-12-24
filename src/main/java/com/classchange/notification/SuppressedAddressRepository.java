package com.classchange.notification;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SuppressedAddressRepository extends JpaRepository<SuppressedAddress, String> {
}
