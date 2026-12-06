package com.example.library.controller;

import com.example.library.entity.Loan;
import com.example.library.entity.Member;
import com.example.library.repository.MemberRepository;
import com.example.library.service.LoanService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
public class LoanController {
    public record BorrowRequest(@NotNull Long bookId, @NotNull Long memberId) {}

    private final LoanService loanService;
    private final MemberRepository memberRepository;

    public LoanController(LoanService loanService, MemberRepository memberRepository) {
        this.loanService = loanService;
        this.memberRepository = memberRepository;
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public Member registerMember(@Valid @RequestBody Member member) {
        return memberRepository.save(member);
    }

    @PostMapping("/loans/borrow")
    @ResponseStatus(HttpStatus.CREATED)
    public Loan borrow(@Valid @RequestBody BorrowRequest request) {
        return loanService.borrowBook(request.bookId(), request.memberId(), LocalDate.now());
    }

    @PostMapping("/loans/{id}/return")
    public Loan returnLoan(@PathVariable Long id) {
        return loanService.returnBook(id, LocalDate.now());
    }

    @GetMapping("/members/{memberId}/loans")
    public List<Loan> memberLoans(@PathVariable Long memberId) {
        return loanService.getMemberLoans(memberId);
    }
}
