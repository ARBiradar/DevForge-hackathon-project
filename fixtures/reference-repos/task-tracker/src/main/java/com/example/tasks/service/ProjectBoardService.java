package com.example.tasks.service;

import com.example.tasks.entity.ProjectBoard;
import com.example.tasks.repository.ProjectBoardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class ProjectBoardService {
    private final ProjectBoardRepository boardRepository;

    public ProjectBoardService(ProjectBoardRepository boardRepository) {
        this.boardRepository = boardRepository;
    }

    public List<ProjectBoard> listAll() {
        return boardRepository.findAll();
    }

    public ProjectBoard getById(Long id) {
        return boardRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Board not found: " + id));
    }

    @Transactional
    public ProjectBoard create(ProjectBoard board) {
        if (boardRepository.findByCodeIgnoreCase(board.getCode()).isPresent()) {
            throw new IllegalStateException("Duplicate board code: " + board.getCode());
        }
        return boardRepository.save(board);
    }
}
