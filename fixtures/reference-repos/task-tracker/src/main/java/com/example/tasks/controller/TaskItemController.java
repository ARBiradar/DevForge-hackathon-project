package com.example.tasks.controller;

import com.example.tasks.entity.TaskComment;
import com.example.tasks.entity.TaskItem;
import com.example.tasks.service.TaskItemService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tasks")
public class TaskItemController {
    private final TaskItemService taskService;

    public TaskItemController(TaskItemService taskService) {
        this.taskService = taskService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskItem create(@Valid @RequestBody TaskItem item) {
        return taskService.create(item);
    }

    @GetMapping("/{id}")
    public TaskItem get(@PathVariable Long id) {
        return taskService.getById(id);
    }

    @GetMapping
    public List<TaskItem> listByBoard(@RequestParam Long boardId, @RequestParam(required = false) TaskItem.Status status) {
        return taskService.listByBoard(boardId, status);
    }

    @PatchMapping("/{id}/status")
    public TaskItem transition(@PathVariable Long id, @RequestBody Map<String, TaskItem.Status> body) {
        TaskItem.Status status = body.get("status");
        if (status == null) {
            throw new IllegalArgumentException("status is required");
        }
        return taskService.transition(id, status);
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskComment addComment(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return taskService.addComment(id, body.get("author"), body.get("body"));
    }

    @GetMapping("/{id}/comments")
    public List<TaskComment> listComments(@PathVariable Long id) {
        return taskService.listComments(id);
    }
}
