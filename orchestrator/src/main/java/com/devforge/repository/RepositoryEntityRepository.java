package com.devforge.repository;

import com.devforge.domain.RepositoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface RepositoryEntityRepository extends JpaRepository<RepositoryEntity, UUID> {
    List<RepositoryEntity> findAllByOrderByCreatedAtDesc();
    List<RepositoryEntity> findByOwnerUsernameOrderByCreatedAtDesc(String ownerUsername);
}
