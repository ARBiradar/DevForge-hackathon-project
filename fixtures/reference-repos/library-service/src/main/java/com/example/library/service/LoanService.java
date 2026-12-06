package com.example.library.service;

import com.example.library.entity.Book;
import com.example.library.entity.Loan;
import com.example.library.entity.Member;
import com.example.library.repository.BookRepository;
import com.example.library.repository.LoanRepository;
import com.example.library.repository.MemberRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class LoanService {
    public static final int MAX_ACTIVE_LOANS = 3;
    public static final int LOAN_DAYS = 14;
    public static final BigDecimal DAILY_LATE_FEE = new BigDecimal("1.50");

    private final LoanRepository loanRepository;
    private final BookRepository bookRepository;
    private final MemberRepository memberRepository;

    public LoanService(LoanRepository loanRepository, BookRepository bookRepository, MemberRepository memberRepository) {
        this.loanRepository = loanRepository;
        this.bookRepository = bookRepository;
        this.memberRepository = memberRepository;
    }

    @Transactional
    public Loan borrowBook(Long bookId, Long memberId, LocalDate today) {
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new IllegalArgumentException("Book not found: " + bookId));
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found: " + memberId));
        if (!member.isActive()) {
            throw new IllegalStateException("Member account is inactive");
        }
        if (book.getAvailableCopies() <= 0) {
            throw new IllegalStateException("No copies available for ISBN: " + book.getIsbn());
        }
        if (loanRepository.countByMemberIdAndStatus(memberId, Loan.Status.ACTIVE) >= MAX_ACTIVE_LOANS) {
            throw new IllegalStateException("Member reached maximum active loans");
        }
        book.setAvailableCopies(book.getAvailableCopies() - 1);
        bookRepository.save(book);

        Loan loan = new Loan();
        loan.setBookId(bookId);
        loan.setMemberId(memberId);
        loan.setBorrowedDate(today);
        loan.setDueDate(today.plusDays(LOAN_DAYS));
        return loanRepository.save(loan);
    }

    @Transactional
    public Loan returnBook(Long loanId, LocalDate returnDate) {
        Loan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new IllegalArgumentException("Loan not found: " + loanId));
        if (loan.getStatus() == Loan.Status.RETURNED) {
            throw new IllegalStateException("Loan already returned: " + loanId);
        }
        Book book = bookRepository.findById(loan.getBookId())
                .orElseThrow(() -> new IllegalArgumentException("Book not found: " + loan.getBookId()));
        book.setAvailableCopies(book.getAvailableCopies() + 1);
        bookRepository.save(book);

        long overdueDays = ChronoUnit.DAYS.between(loan.getDueDate(), returnDate);
        loan.setReturnedDate(returnDate);
        loan.setStatus(Loan.Status.RETURNED);
        loan.setLateFee(overdueDays > 0 ? DAILY_LATE_FEE.multiply(BigDecimal.valueOf(overdueDays)) : BigDecimal.ZERO);
        return loanRepository.save(loan);
    }

    public List<Loan> getMemberLoans(Long memberId) {
        return loanRepository.findByMemberId(memberId);
    }
}
