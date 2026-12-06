package com.example.tasks.service;

import com.example.tasks.entity.ProjectBoard;
import com.example.tasks.repository.ProjectBoardRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectBoardServiceTest {
    @Mock private ProjectBoardRepository boardRepository;
    private ProjectBoardService boardService;

    @BeforeEach
    void setUp() {
        boardService = new ProjectBoardService(boardRepository);
    }

    @Test void listAll_returnsBoards() {
        when(boardRepository.findAll()).thenReturn(List.of(new ProjectBoard("ENG", "Engineering")));
        assertThat(boardService.listAll()).hasSize(1);
    }

    @Test void getById_found_returnsBoard() {
        when(boardRepository.findById(1L)).thenReturn(Optional.of(new ProjectBoard("ENG", "Engineering")));
        assertThat(boardService.getById(1L).getCode()).isEqualTo("ENG");
    }

    @Test void getById_missing_throws() {
        when(boardRepository.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> boardService.getById(9L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void create_uniqueCode_saves() {
        ProjectBoard board = new ProjectBoard("OPS", "Operations");
        when(boardRepository.findByCodeIgnoreCase("OPS")).thenReturn(Optional.empty());
        when(boardRepository.save(board)).thenReturn(board);
        assertThat(boardService.create(board).getName()).isEqualTo("Operations");
    }

    @Test void create_duplicateCode_throws() {
        ProjectBoard board = new ProjectBoard("OPS", "Operations");
        when(boardRepository.findByCodeIgnoreCase("OPS")).thenReturn(Optional.of(board));
        assertThatThrownBy(() -> boardService.create(board)).isInstanceOf(IllegalStateException.class);
    }
}
