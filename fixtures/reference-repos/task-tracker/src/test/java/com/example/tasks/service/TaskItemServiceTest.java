package com.example.tasks.service;

import com.example.tasks.entity.ProjectBoard;
import com.example.tasks.entity.TaskComment;
import com.example.tasks.entity.TaskItem;
import com.example.tasks.repository.ProjectBoardRepository;
import com.example.tasks.repository.TaskCommentRepository;
import com.example.tasks.repository.TaskItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskItemServiceTest {
    @Mock private TaskItemRepository taskRepo;
    @Mock private ProjectBoardRepository boardRepo;
    @Mock private TaskCommentRepository commentRepo;
    private TaskItemService taskService;

    @BeforeEach
    void setUp() {
        taskService = new TaskItemService(taskRepo, boardRepo, commentRepo);
    }

    @Test void create_validBoard_savesTask() {
        TaskItem item = new TaskItem();
        item.setBoardId(1L);
        item.setTitle("Implement search");
        when(boardRepo.findById(1L)).thenReturn(Optional.of(new ProjectBoard("ENG", "Engineering")));
        when(taskRepo.save(item)).thenReturn(item);
        assertThat(taskService.create(item).getTitle()).isEqualTo("Implement search");
    }

    @Test void create_missingBoard_throws() {
        TaskItem item = new TaskItem();
        item.setBoardId(99L);
        item.setTitle("Orphan task");
        when(boardRepo.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> taskService.create(item)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void getById_missing_throws() {
        when(taskRepo.findById(88L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> taskService.getById(88L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void listByBoard_withNullStatus_listsAll() {
        when(taskRepo.findByBoardId(1L)).thenReturn(List.of(new TaskItem()));
        assertThat(taskService.listByBoard(1L, null)).hasSize(1);
    }

    @Test void listByBoard_withStatus_filtersByStatus() {
        when(taskRepo.findByBoardIdAndStatus(1L, TaskItem.Status.IN_PROGRESS)).thenReturn(List.of(new TaskItem()));
        assertThat(taskService.listByBoard(1L, TaskItem.Status.IN_PROGRESS)).hasSize(1);
    }

    @Test void transition_todoToInProgress_succeeds() {
        TaskItem item = new TaskItem();
        item.setStatus(TaskItem.Status.TODO);
        when(taskRepo.findById(1L)).thenReturn(Optional.of(item));
        when(taskRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(taskService.transition(1L, TaskItem.Status.IN_PROGRESS).getStatus()).isEqualTo(TaskItem.Status.IN_PROGRESS);
    }

    @Test void transition_inProgressToDone_succeeds() {
        TaskItem item = new TaskItem();
        item.setStatus(TaskItem.Status.IN_PROGRESS);
        when(taskRepo.findById(1L)).thenReturn(Optional.of(item));
        when(taskRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(taskService.transition(1L, TaskItem.Status.DONE).getStatus()).isEqualTo(TaskItem.Status.DONE);
    }

    @Test void transition_doneToTodo_throws() {
        TaskItem item = new TaskItem();
        item.setStatus(TaskItem.Status.DONE);
        when(taskRepo.findById(1L)).thenReturn(Optional.of(item));
        assertThatThrownBy(() -> taskService.transition(1L, TaskItem.Status.TODO)).isInstanceOf(IllegalStateException.class);
    }

    @Test void addComment_valid_trimsAndSaves() {
        when(taskRepo.findById(1L)).thenReturn(Optional.of(new TaskItem()));
        when(commentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        TaskComment c = taskService.addComment(1L, " alice ", " looks good ");
        assertThat(c.getAuthor()).isEqualTo("alice");
        assertThat(c.getBody()).isEqualTo("looks good");
    }

    @Test void addComment_blankBody_throws() {
        when(taskRepo.findById(1L)).thenReturn(Optional.of(new TaskItem()));
        assertThatThrownBy(() -> taskService.addComment(1L, "alice", "   ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void addComment_blankAuthor_throws() {
        when(taskRepo.findById(1L)).thenReturn(Optional.of(new TaskItem()));
        assertThatThrownBy(() -> taskService.addComment(1L, "", "ok")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void listComments_delegates() {
        when(commentRepo.findByTaskIdOrderByCreatedAtAsc(1L)).thenReturn(List.of(new TaskComment()));
        assertThat(taskService.listComments(1L)).hasSize(1);
    }

    @Test void totalStoryPoints_sumsPoints() {
        TaskItem a = new TaskItem(); a.setStoryPoints(3);
        TaskItem b = new TaskItem(); b.setStoryPoints(5);
        when(taskRepo.findByBoardIdAndStatus(1L, TaskItem.Status.DONE)).thenReturn(List.of(a, b));
        assertThat(taskService.totalStoryPoints(1L, TaskItem.Status.DONE)).isEqualTo(8);
    }
}
