package dev.fairbook.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyJpaRepository extends JpaRepository<IdempotencyEntity, String> {

    List<IdempotencyEntity> findByOperation(String operation);
}
