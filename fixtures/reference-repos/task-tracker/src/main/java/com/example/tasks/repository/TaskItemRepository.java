package com.example.tasks.repository;

import com.example.tasks.entity.TaskItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TaskItemRepository extends JpaRepository<TaskItem, Long> {
    List<TaskItem> findByBoardId(Long boardId);
    List<TaskItem> findByBoardIdAndStatus(Long boardId, TaskItem.Status status);
}
