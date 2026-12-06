package com.example.tasks.repository;

import com.example.tasks.entity.ProjectBoard;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ProjectBoardRepository extends JpaRepository<ProjectBoard, Long> {
    Optional<ProjectBoard> findByCodeIgnoreCase(String code);
}
