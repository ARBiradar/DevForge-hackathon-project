package com.example.tasks.controller;

import com.example.tasks.entity.ProjectBoard;
import com.example.tasks.service.ProjectBoardService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/boards")
public class ProjectBoardController {
    private final ProjectBoardService boardService;

    public ProjectBoardController(ProjectBoardService boardService) {
        this.boardService = boardService;
    }

    @GetMapping
    public List<ProjectBoard> list() {
        return boardService.listAll();
    }

    @GetMapping("/{id}")
    public ProjectBoard get(@PathVariable Long id) {
        return boardService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectBoard create(@Valid @RequestBody ProjectBoard board) {
        return boardService.create(board);
    }
}
