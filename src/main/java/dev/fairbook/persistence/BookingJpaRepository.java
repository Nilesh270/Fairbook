package dev.fairbook.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingJpaRepository extends JpaRepository<BookingEntity, String> {

    List<BookingEntity> findByStatus(String status);
}
