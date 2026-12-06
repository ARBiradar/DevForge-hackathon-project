package com.example.library.service;

import com.example.library.entity.Book;
import com.example.library.entity.Loan;
import com.example.library.entity.Member;
import com.example.library.repository.BookRepository;
import com.example.library.repository.LoanRepository;
import com.example.library.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LoanServiceTest {
    @Mock private LoanRepository loanRepository;
    @Mock private BookRepository bookRepository;
    @Mock private MemberRepository memberRepository;
    private LoanService loanService;

    @BeforeEach
    void setUp() {
        loanService = new LoanService(loanRepository, bookRepository, memberRepository);
    }

    @Test
    void borrowBook_decrementsAvailableCopiesAndSetsDueDate() {
        Book book = new Book("ISBN-1", "Java", "Bloch", 2);
        Member member = new Member("Alice", "alice@example.com");
        when(bookRepository.findById(1L)).thenReturn(Optional.of(book));
        when(memberRepository.findById(2L)).thenReturn(Optional.of(member));
        when(loanRepository.countByMemberIdAndStatus(2L, Loan.Status.ACTIVE)).thenReturn(0L);
        when(loanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LocalDate today = LocalDate.of(2026, 11, 1);
        Loan loan = loanService.borrowBook(1L, 2L, today);
        assertThat(book.getAvailableCopies()).isEqualTo(1);
        assertThat(loan.getDueDate()).isEqualTo(today.plusDays(14));
        assertThat(loan.getStatus()).isEqualTo(Loan.Status.ACTIVE);
    }

    @Test
    void borrowBook_missingBook_throws() {
        when(bookRepository.findById(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> loanService.borrowBook(1L, 2L, LocalDate.now()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void borrowBook_missingMember_throws() {
        when(bookRepository.findById(1L)).thenReturn(Optional.of(new Book("1", "T", "A", 1)));
        when(memberRepository.findById(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> loanService.borrowBook(1L, 2L, LocalDate.now()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void borrowBook_inactiveMember_throws() {
        Member m = new Member("Bob", "bob@example.com");
        m.setActive(false);
        when(bookRepository.findById(1L)).thenReturn(Optional.of(new Book("1", "T", "A", 1)));
        when(memberRepository.findById(2L)).thenReturn(Optional.of(m));
        assertThatThrownBy(() -> loanService.borrowBook(1L, 2L, LocalDate.now()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void borrowBook_noCopiesLeft_throws() {
        Book book = new Book("1", "T", "A", 0);
        when(bookRepository.findById(1L)).thenReturn(Optional.of(book));
        when(memberRepository.findById(2L)).thenReturn(Optional.of(new Member("Bob", "bob@example.com")));
        assertThatThrownBy(() -> loanService.borrowBook(1L, 2L, LocalDate.now()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void borrowBook_maxLoansReached_throws() {
        when(bookRepository.findById(1L)).thenReturn(Optional.of(new Book("1", "T", "A", 3)));
        when(memberRepository.findById(2L)).thenReturn(Optional.of(new Member("Bob", "bob@example.com")));
        when(loanRepository.countByMemberIdAndStatus(2L, Loan.Status.ACTIVE)).thenReturn(3L);
        assertThatThrownBy(() -> loanService.borrowBook(1L, 2L, LocalDate.now()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void returnBook_onTime_zeroLateFee() {
        Book book = new Book("1", "T", "A", 2);
        book.setAvailableCopies(1);
        Loan loan = new Loan();
        loan.setBookId(1L);
        loan.setMemberId(2L);
        loan.setBorrowedDate(LocalDate.of(2026, 11, 1));
        loan.setDueDate(LocalDate.of(2026, 11, 15));

        when(loanRepository.findById(10L)).thenReturn(Optional.of(loan));
        when(bookRepository.findById(1L)).thenReturn(Optional.of(book));
        when(loanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Loan returned = loanService.returnBook(10L, LocalDate.of(2026, 11, 15));
        assertThat(returned.getLateFee()).isEqualByComparingTo("0.00");
        assertThat(returned.getStatus()).isEqualTo(Loan.Status.RETURNED);
        assertThat(book.getAvailableCopies()).isEqualTo(2);
    }

    @Test
    void returnBook_overdue_calculatesLateFee() {
        Book book = new Book("1", "T", "A", 2);
        book.setAvailableCopies(1);
        Loan loan = new Loan();
        loan.setBookId(1L);
        loan.setMemberId(2L);
        loan.setBorrowedDate(LocalDate.of(2026, 11, 1));
        loan.setDueDate(LocalDate.of(2026, 11, 15));

        when(loanRepository.findById(10L)).thenReturn(Optional.of(loan));
        when(bookRepository.findById(1L)).thenReturn(Optional.of(book));
        when(loanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Loan returned = loanService.returnBook(10L, LocalDate.of(2026, 11, 19));
        assertThat(returned.getLateFee()).isEqualByComparingTo("6.00");
    }

    @Test
    void returnBook_alreadyReturned_throws() {
        Loan loan = new Loan();
        loan.setStatus(Loan.Status.RETURNED);
        when(loanRepository.findById(10L)).thenReturn(Optional.of(loan));
        assertThatThrownBy(() -> loanService.returnBook(10L, LocalDate.now())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void returnBook_missingLoan_throws() {
        when(loanRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> loanService.returnBook(99L, LocalDate.now())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getMemberLoans_delegates() {
        when(loanRepository.findByMemberId(2L)).thenReturn(List.of(new Loan()));
        assertThat(loanService.getMemberLoans(2L)).hasSize(1);
    }
}
