package com.salonbooking.repository;

import com.salonbooking.domain.Stylist;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StylistRepository extends JpaRepository<Stylist, Long> {

    Optional<Stylist> findByAccountId(Long accountId);
}
