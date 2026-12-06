package com.example.library.controller;

import com.example.library.entity.Book;
import com.example.library.entity.Member;
import com.example.library.repository.BookRepository;
import com.example.library.repository.LoanRepository;
import com.example.library.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class LibraryControllerIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private BookRepository bookRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private LoanRepository loanRepository;

    @BeforeEach
    void clean() {
        loanRepository.deleteAll();
        bookRepository.deleteAll();
        memberRepository.deleteAll();
    }

    @Test void addAndGetBook_succeeds() throws Exception {
        mockMvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isbn\":\"978-01\",\"title\":\"Effective Java\",\"author\":\"Joshua Bloch\",\"totalCopies\":3}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.availableCopies").value(3));
        mockMvc.perform(get("/api/books")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void addBook_duplicateIsbn_returns409() throws Exception {
        String body = "{\"isbn\":\"978-02\",\"title\":\"T1\",\"author\":\"A1\",\"totalCopies\":1}";
        mockMvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mockMvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
    }

    @Test void addBook_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON)
                .content("{\"isbn\":\"\",\"title\":\"\",\"author\":\"\",\"totalCopies\":0}")).andExpect(status().isBadRequest());
    }

    @Test void getBook_notFound_returns404() throws Exception {
        mockMvc.perform(get("/api/books/999")).andExpect(status().isNotFound());
    }

    @Test void filterBooksByAuthor_returnsMatching() throws Exception {
        bookRepository.save(new Book("I1", "Clean Architecture", "Robert Martin", 2));
        bookRepository.save(new Book("I2", "Spring in Action", "Craig Walls", 2));
        mockMvc.perform(get("/api/books?author=Martin")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].isbn").value("I1"));
    }

    @Test void registerMember_succeeds() throws Exception {
        mockMvc.perform(post("/api/members").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Jane Doe\",\"email\":\"jane@example.com\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true));
    }

    @Test void borrowAndReturnBook_updatesAvailableCopies() throws Exception {
        Book book = bookRepository.save(new Book("B1", "Algorithms", "Sedgewick", 2));
        Member member = memberRepository.save(new Member("Sam", "sam@example.com"));

        String resp = mockMvc.perform(post("/api/loans/borrow").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookId\":" + book.getId() + ",\"memberId\":" + member.getId() + "}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        String loanId = resp.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(get("/api/books/" + book.getId())).andExpect(jsonPath("$.availableCopies").value(1));

        mockMvc.perform(post("/api/loans/" + loanId + "/return"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RETURNED"));

        mockMvc.perform(get("/api/books/" + book.getId())).andExpect(jsonPath("$.availableCopies").value(2));
    }

    @Test void borrowBook_unavailableCopy_returns409() throws Exception {
        Book book = bookRepository.save(new Book("B2", "Rare", "Author", 0));
        Member member = memberRepository.save(new Member("Sam", "sam2@example.com"));
        mockMvc.perform(post("/api/loans/borrow").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookId\":" + book.getId() + ",\"memberId\":" + member.getId() + "}"))
                .andExpect(status().isConflict());
    }

    @Test void memberLoans_listsHistory() throws Exception {
        Book book = bookRepository.save(new Book("B3", "Testing", "Beck", 2));
        Member member = memberRepository.save(new Member("Lee", "lee@example.com"));
        mockMvc.perform(post("/api/loans/borrow").contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookId\":" + book.getId() + ",\"memberId\":" + member.getId() + "}")).andExpect(status().isCreated());
        mockMvc.perform(get("/api/members/" + member.getId() + "/loans"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void returnBook_missingLoan_returns404() throws Exception {
        mockMvc.perform(post("/api/loans/8888/return")).andExpect(status().isNotFound());
    }

    @Test void borrowBook_exceedingMaxActiveLoans_returns409() throws Exception {
        Member member = memberRepository.save(new Member("Max", "max@example.com"));
        for (int i = 1; i <= 3; i++) {
            Book b = bookRepository.save(new Book("M-" + i, "Book " + i, "Auth", 1));
            mockMvc.perform(post("/api/loans/borrow").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"bookId\":" + b.getId() + ",\"memberId\":" + member.getId() + "}")).andExpect(status().isCreated());
        }
        Book b4 = bookRepository.save(new Book("M-4", "Book 4", "Auth", 1));
        mockMvc.perform(post("/api/loans/borrow").contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookId\":" + b4.getId() + ",\"memberId\":" + member.getId() + "}")).andExpect(status().isConflict());
    }

    @Test void borrowBook_unknownBook_returns404() throws Exception {
        Member member = memberRepository.save(new Member("Ana", "ana@example.com"));
        mockMvc.perform(post("/api/loans/borrow").contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookId\":99999,\"memberId\":" + member.getId() + "}")).andExpect(status().isNotFound());
    }
}
