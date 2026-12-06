package com.example.library.service;

import com.example.library.entity.Book;
import com.example.library.repository.BookRepository;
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
class BookServiceTest {
    @Mock private BookRepository bookRepository;
    private BookService bookService;

    @BeforeEach
    void setUp() {
        bookService = new BookService(bookRepository);
    }

    @Test
    void list_nullAuthor_returnsAll() {
        when(bookRepository.findAll()).thenReturn(List.of(new Book("111", "Clean Code", "Martin", 3)));
        assertThat(bookService.list(null)).hasSize(1);
    }

    @Test
    void list_blankAuthor_returnsAll() {
        when(bookRepository.findAll()).thenReturn(List.of());
        assertThat(bookService.list("  ")).isEmpty();
    }

    @Test
    void list_withAuthor_filtersByAuthor() {
        when(bookRepository.findByAuthorContainingIgnoreCase("Martin")).thenReturn(List.of(new Book("111", "Clean Code", "Martin", 3)));
        assertThat(bookService.list(" Martin ")).hasSize(1);
    }

    @Test
    void getById_found_returnsBook() {
        when(bookRepository.findById(1L)).thenReturn(Optional.of(new Book("111", "DDD", "Evans", 2)));
        assertThat(bookService.getById(1L).getTitle()).isEqualTo("DDD");
    }

    @Test
    void getById_missing_throws() {
        when(bookRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> bookService.getById(99L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void addBook_setsAvailableCopiesAndSaves() {
        Book b = new Book("222", "Refactoring", "Fowler", 4);
        b.setAvailableCopies(0);
        when(bookRepository.findByIsbn("222")).thenReturn(Optional.empty());
        when(bookRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(bookService.addBook(b).getAvailableCopies()).isEqualTo(4);
    }

    @Test
    void addBook_duplicateIsbn_throws() {
        Book b = new Book("222", "Refactoring", "Fowler", 4);
        when(bookRepository.findByIsbn("222")).thenReturn(Optional.of(b));
        assertThatThrownBy(() -> bookService.addBook(b)).isInstanceOf(IllegalStateException.class);
    }
}
