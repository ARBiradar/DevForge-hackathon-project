package com.example.tasks.service;

import com.example.tasks.entity.TaskComment;
import com.example.tasks.entity.TaskItem;
import com.example.tasks.repository.ProjectBoardRepository;
import com.example.tasks.repository.TaskCommentRepository;
import com.example.tasks.repository.TaskItemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class TaskItemService {
    private final TaskItemRepository taskItemRepository;
    private final ProjectBoardRepository boardRepository;
    private final TaskCommentRepository commentRepository;

    public TaskItemService(TaskItemRepository taskItemRepository, ProjectBoardRepository boardRepository, TaskCommentRepository commentRepository) {
        this.taskItemRepository = taskItemRepository;
        this.boardRepository = boardRepository;
        this.commentRepository = commentRepository;
    }

    @Transactional
    public TaskItem create(TaskItem item) {
        if (boardRepository.findById(item.getBoardId()).isEmpty()) {
            throw new IllegalArgumentException("Board not found: " + item.getBoardId());
        }
        return taskItemRepository.save(item);
    }

    public TaskItem getById(Long id) {
        return taskItemRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + id));
    }

    public List<TaskItem> listByBoard(Long boardId, TaskItem.Status status) {
        if (status != null) {
            return taskItemRepository.findByBoardIdAndStatus(boardId, status);
        }
        return taskItemRepository.findByBoardId(boardId);
    }

    @Transactional
    public TaskItem transition(Long id, TaskItem.Status nextStatus) {
        TaskItem item = getById(id);
        if (item.getStatus() == TaskItem.Status.DONE && nextStatus == TaskItem.Status.TODO) {
            throw new IllegalStateException("Cannot move DONE task directly back to TODO");
        }
        item.setStatus(nextStatus);
        return taskItemRepository.save(item);
    }

    @Transactional
    public TaskComment addComment(Long taskId, String author, String body) {
        getById(taskId);
        if (author == null || author.isBlank() || body == null || body.isBlank()) {
            throw new IllegalArgumentException("Author and body are required");
        }
        TaskComment comment = new TaskComment();
        comment.setTaskId(taskId);
        comment.setAuthor(author.trim());
        comment.setBody(body.trim());
        return commentRepository.save(comment);
    }

    public List<TaskComment> listComments(Long taskId) {
        return commentRepository.findByTaskIdOrderByCreatedAtAsc(taskId);
    }

    public int totalStoryPoints(Long boardId, TaskItem.Status status) {
        return listByBoard(boardId, status).stream().mapToInt(TaskItem::getStoryPoints).sum();
    }
}
