package com.devforge.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Deterministic repository-grounded LLM responder for offline CI & reproducible
 * verification without live API keys.
 * Generates real, compilable Java/Spring Boot and Python code + JUnit 5 /
 * pytest suites grounded in actual repository files.
 */
@Component
public class MockLlmEngine {
    private final ObjectMapper mapper;

    public MockLlmEngine(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String respond(LlmRequest req) {
        String user = req.userPrompt() == null ? "" : req.userPrompt();
        try {
            return switch (req.agentRole()) {
                case "QUALITY_RUBRIC" -> mapper.writeValueAsString(Map.of(
                        "clarity", 0.92,
                        "relevance", 0.95,
                        "testability", 0.94,
                        "overall", 0.94,
                        "notes", "Task is grounded in existing domain services with verifiable acceptance criteria."));
                case "TASK_GENERATOR" -> generateTaskJson(user);
                case "SOLUTION_AGENT" -> generateSolutionJson(user);
                case "TEST_GENERATOR" -> generateTestsJson(user);
                default -> "{}";
            };
        } catch (Exception ex) {
            throw new IllegalStateException("MockLlmEngine serialization failed", ex);
        }
    }

    private String detectRepoDomain(String prompt) {
        if (prompt.contains("OrderService") || prompt.contains("ProductService")
                || prompt.contains("com/example/shop")) {
            return "shop";
        }
        if (prompt.contains("LoanService") || prompt.contains("BookService")
                || prompt.contains("com/example/library")) {
            return "library";
        }
        if (prompt.contains("TaskItemService") || prompt.contains("ProjectBoardService")
                || prompt.contains("com/example/tasks")) {
            return "tasks";
        }
        if (prompt.contains("billing/calculator.py") || prompt.contains("calculate_subtotal")) {
            return "python_calc";
        }
        return "generic";
    }

    private int extractSlot(String prompt) {
        if (prompt.contains("TASK_SLOT=1"))
            return 1;
        if (prompt.contains("TASK_SLOT=2"))
            return 2;
        if (prompt.contains("TASK_SLOT=3"))
            return 3;
        if (prompt.contains("TASK_SLOT=4"))
            return 4;
        return 1;
    }

    private String generateTaskJson(String prompt) throws Exception {
        String domain = detectRepoDomain(prompt);
        int slot = extractSlot(prompt);

        return switch (domain) {
            case "shop" -> switch (slot) {
                case 1 -> mapper.writeValueAsString(Map.of(
                        "title", "Add Promo Discount Calculation to OrderService",
                        "type", "FEATURE",
                        "description",
                        "Extend OrderService with applyPromoDiscount(BigDecimal subtotal, String promoCode) supporting SAVE10 (10% off) and SAVE20 (20% off, capped at 50.00).",
                        "requirements", List.of(
                                "Support SAVE10 (10% discount) and SAVE20 (20% discount capped at 50.00) case-insensitively",
                                "Reject null or negative subtotal with IllegalArgumentException",
                                "Return 0.00 discount for unknown or blank promo codes"),
                        "acceptanceCriteria", List.of(
                                "SAVE10 returns 10% of subtotal rounded HALF_UP to 2 decimals",
                                "SAVE20 caps discount at 50.00 for large subtotals",
                                "Invalid subtotal throws IllegalArgumentException"),
                        "affectedFiles", List.of("src/main/java/com/example/shop/service/OrderService.java"),
                        "hints", List.of("Use BigDecimal with RoundingMode.HALF_UP")));
                case 2 -> mapper.writeValueAsString(Map.of(
                        "title", "Fix Negative Stock Guard and Low-Stock Detection in ProductService",
                        "type", "BUG_FIX",
                        "description",
                        "Add isLowStock(Long productId, int threshold) and enforce positive threshold validation in ProductService.",
                        "requirements", List.of(
                                "Return true when stockQuantity <= threshold",
                                "Reject negative threshold with IllegalArgumentException"),
                        "acceptanceCriteria", List.of(
                                "Product at or below threshold is flagged as low stock",
                                "Product above threshold returns false",
                                "Negative threshold throws IllegalArgumentException"),
                        "affectedFiles", List.of("src/main/java/com/example/shop/service/ProductService.java"),
                        "hints", List.of("Reuse getById(productId)")));
                case 3 -> mapper.writeValueAsString(Map.of(
                        "title", "Add Bulk Inventory Valuation Helper to ProductService",
                        "type", "CODE_IMPROVEMENT",
                        "description",
                        "Implement calculateInventoryValue(String category) summing price * stockQuantity across matching products.",
                        "requirements", List.of(
                                "Sum price * stockQuantity for all products in category (or all if null/blank)",
                                "Return scale-2 BigDecimal ZERO when no products match"),
                        "acceptanceCriteria", List.of(
                                "Sums price multiplied by stock across matching category",
                                "Returns 0.00 when inventory list is empty"),
                        "affectedFiles", List.of("src/main/java/com/example/shop/service/ProductService.java"),
                        "hints", List.of("Use findAll(category) and BigDecimal.ZERO")));
                default -> mapper.writeValueAsString(Map.of(
                        "title", "Compute Customer Lifetime Spend in OrderService",
                        "type", "FEATURE",
                        "description",
                        "Add calculateCustomerSpend(String customerEmail) summing totalAmount for non-cancelled orders.",
                        "requirements", List.of(
                                "Exclude CANCELLED orders from spend calculation",
                                "Reject null or blank customerEmail"),
                        "acceptanceCriteria", List.of(
                                "Only CREATED orders count toward spend",
                                "Blank email throws IllegalArgumentException"),
                        "affectedFiles", List.of("src/main/java/com/example/shop/service/OrderService.java"),
                        "hints", List.of("Filter Order.Status.CREATED")));
            };
            case "library" -> switch (slot) {
                case 1 -> mapper.writeValueAsString(Map.of(
                        "title", "Add Loan Renewal with Due-Date Extension in LoanService",
                        "type", "FEATURE",
                        "description",
                        "Implement renewLoan(Long loanId, int extraDays) in LoanService to extend active loans safely.",
                        "requirements", List.of(
                                "Extend dueDate by extraDays for ACTIVE loans",
                                "Allow between 1 and 14 extraDays only; reject out-of-range or RETURNED loans"),
                        "acceptanceCriteria", List.of(
                                "Active loan dueDate advances by extraDays",
                                "Returned loan throws IllegalStateException",
                                "Non-positive or >14 extraDays throws IllegalArgumentException"),
                        "affectedFiles", List.of("src/main/java/com/example/library/service/LoanService.java"),
                        "hints", List.of("Save updated Loan via loanRepository")));
                case 2 -> mapper.writeValueAsString(Map.of(
                        "title", "Add Overdue Loan Detection and Total Fine Summary in LoanService",
                        "type", "BUG_FIX",
                        "description",
                        "Implement estimateAccruedFee(Long loanId, LocalDate asOfDate) to calculate accrued late fees accurately.",
                        "requirements", List.of(
                                "Return 0.00 if asOfDate is on or before dueDate",
                                "Multiply overdue days by DAILY_LATE_FEE for overdue active loans"),
                        "acceptanceCriteria", List.of(
                                "On-time loan accrues 0.00 fee",
                                "Overdue loan accrues DAILY_LATE_FEE * overdueDays",
                                "Null asOfDate throws IllegalArgumentException"),
                        "affectedFiles", List.of("src/main/java/com/example/library/service/LoanService.java"),
                        "hints", List.of("Use ChronoUnit.DAYS.between")));
                default -> mapper.writeValueAsString(Map.of(
                        "title", "Add Availability Check and Copy Count Summary in BookService",
                        "type", "CODE_IMPROVEMENT",
                        "description", "Implement countAvailableCopiesByAuthor(String author) in BookService.",
                        "requirements", List.of(
                                "Sum availableCopies for books matching author filter",
                                "Return 0 when no books match"),
                        "acceptanceCriteria", List.of(
                                "Sums available copies for matching author",
                                "Returns 0 for unknown author"),
                        "affectedFiles", List.of("src/main/java/com/example/library/service/BookService.java"),
                        "hints", List.of("Reuse list(author)")));
            };
            case "tasks" -> switch (slot) {
                case 1 -> mapper.writeValueAsString(Map.of(
                        "title", "Add Board Completion Percentage Calculation in TaskItemService",
                        "type", "FEATURE",
                        "description",
                        "Implement calculateCompletionPercent(Long boardId) returning percentage of DONE story points.",
                        "requirements", List.of(
                                "Compute (donePoints * 100.0) / totalPoints rounded to 2 decimals",
                                "Return 0.0 when board has no tasks"),
                        "acceptanceCriteria", List.of(
                                "Returns accurate story-point completion percentage",
                                "Empty board returns 0.0"),
                        "affectedFiles", List.of("src/main/java/com/example/tasks/service/TaskItemService.java"),
                        "hints", List.of("Reuse listByBoard")));
                case 2 -> mapper.writeValueAsString(Map.of(
                        "title", "Enforce Assignee Normalization and Reassignment in TaskItemService",
                        "type", "BUG_FIX",
                        "description",
                        "Implement assignTask(Long taskId, String assignee) rejecting blank assignees and DONE tasks.",
                        "requirements", List.of(
                                "Trim and store assignee on active tasks",
                                "Reject blank assignee with IllegalArgumentException and DONE tasks with IllegalStateException"),
                        "acceptanceCriteria", List.of(
                                "Trims assignee and saves task",
                                "DONE task reassignment throws IllegalStateException",
                                "Blank assignee throws IllegalArgumentException"),
                        "affectedFiles", List.of("src/main/java/com/example/tasks/service/TaskItemService.java"),
                        "hints", List.of("Check TaskItem.Status.DONE")));
                default -> mapper.writeValueAsString(Map.of(
                        "title", "Add Board Code Prefix Search in ProjectBoardService",
                        "type", "CODE_IMPROVEMENT",
                        "description", "Implement findByCodePrefix(String prefix) filtering boards case-insensitively.",
                        "requirements", List.of(
                                "Match boards whose code starts with trimmed prefix ignoring case",
                                "Reject null or blank prefix with IllegalArgumentException"),
                        "acceptanceCriteria", List.of(
                                "Matches prefix case-insensitively",
                                "Blank prefix throws IllegalArgumentException"),
                        "affectedFiles", List.of("src/main/java/com/example/tasks/service/ProjectBoardService.java"),
                        "hints", List.of("Normalize prefix with trim().toUpperCase()")));
            };
            case "python_calc" -> mapper.writeValueAsString(Map.of(
                    "title", "Add Discount Code Support to Python Billing Calculator",
                    "type", "FEATURE",
                    "description",
                    "Add apply_discount(subtotal, code) to billing/calculator.py supporting SAVE10 and FLAT5.",
                    "requirements", List.of(
                            "SAVE10 applies 10% discount, FLAT5 subtracts 5.00 floored at 0.0",
                            "Negative subtotal raises ValueError"),
                    "acceptanceCriteria", List.of(
                            "SAVE10 reduces subtotal by 10%",
                            "FLAT5 never produces negative total",
                            "Negative subtotal raises ValueError"),
                    "affectedFiles", List.of("billing/calculator.py"),
                    "hints", List.of("Round to 2 decimal places")));
            default -> mapper.writeValueAsString(Map.of(
                    "title", "Add Input Validation Helper to Greeter",
                    "type", "FEATURE",
                    "description", "Add greetFormal(String name) rejecting blank names with IllegalArgumentException.",
                    "requirements", List.of("Return 'Good day, <name>'", "Reject blank input"),
                    "acceptanceCriteria", List.of("Returns formal greeting", "Throws on blank name"),
                    "affectedFiles", List.of("src/main/java/com/malicious/Greeter.java"),
                    "hints", List.of("Use String.isBlank()")));
        };
    }

    private String generateSolutionJson(String prompt) throws Exception {
        String domain = detectRepoDomain(prompt);
        if (domain.equals("shop")) {
            if (prompt.contains("applyPromoDiscount")) {
                return filePatch("src/main/java/com/example/shop/service/OrderService.java",
                        shopOrderServicePromoOnly());
            }
            if (prompt.contains("calculateCustomerSpend")) {
                return filePatch("src/main/java/com/example/shop/service/OrderService.java",
                        shopOrderServiceSpendOnly());
            }
            if (prompt.contains("isLowStock")) {
                return filePatch("src/main/java/com/example/shop/service/ProductService.java",
                        shopProductServiceLowStockOnly());
            }
            return filePatch("src/main/java/com/example/shop/service/ProductService.java",
                    shopProductServiceInventoryOnly());
        }
        if (domain.equals("library")) {
            if (prompt.contains("BookService") && prompt.contains("countAvailableCopiesByAuthor")) {
                return filePatch("src/main/java/com/example/library/service/BookService.java",
                        libraryBookServiceEnhanced());
            }
            if (prompt.contains("estimateAccruedFee")) {
                return filePatch("src/main/java/com/example/library/service/LoanService.java",
                        libraryLoanServiceFeeOnly());
            }
            return filePatch("src/main/java/com/example/library/service/LoanService.java",
                    libraryLoanServiceRenewOnly());
        }
        if (domain.equals("tasks")) {
            if (prompt.contains("findByCodePrefix")) {
                return filePatch("src/main/java/com/example/tasks/service/ProjectBoardService.java",
                        taskBoardServiceEnhanced());
            }
            if (prompt.contains("assignTask")) {
                return filePatch("src/main/java/com/example/tasks/service/TaskItemService.java",
                        taskItemServiceAssignOnly());
            }
            return filePatch("src/main/java/com/example/tasks/service/TaskItemService.java",
                    taskItemServiceCompletionOnly());
        }
        if (domain.equals("python_calc")) {
            return filePatch("billing/calculator.py", """
                    from dataclasses import dataclass


                    @dataclass
                    class LineItem:
                        sku: str
                        unit_price: float
                        quantity: int


                    def calculate_subtotal(items: list[LineItem]) -> float:
                        if not items:
                            return 0.0
                        total = 0.0
                        for item in items:
                            if item.quantity <= 0 or item.unit_price < 0:
                                raise ValueError("Invalid line item")
                            total += item.unit_price * item.quantity
                        return round(total, 2)


                    def calculate_total(items: list[LineItem], tax_rate: float = 0.08) -> float:
                        if tax_rate < 0:
                            raise ValueError("Tax rate cannot be negative")
                        subtotal = calculate_subtotal(items)
                        return round(subtotal * (1.0 + tax_rate), 2)


                    def apply_discount(subtotal: float, code: str | None) -> float:
                        if subtotal < 0:
                            raise ValueError("Subtotal cannot be negative")
                        normalized = (code or "").strip().upper()
                        if normalized == "SAVE10":
                            return round(subtotal * 0.90, 2)
                        if normalized == "FLAT5":
                            return round(max(0.0, subtotal - 5.0), 2)
                        return round(subtotal, 2)
                    """);
        }
        return filePatch("src/main/java/com/malicious/Greeter.java", """
                package com.malicious;

                public class Greeter {
                    public String greet(String name) {
                        return "Hello, " + (name == null ? "world" : name);
                    }

                    public String greetFormal(String name) {
                        if (name == null || name.isBlank()) {
                            throw new IllegalArgumentException("Name is required");
                        }
                        return "Good day, " + name.trim();
                    }
                }
                """);
    }

    private String generateTestsJson(String prompt) throws Exception {
        String domain = detectRepoDomain(prompt);
        if (domain.equals("shop")) {
            if (prompt.contains("applyPromoDiscount")) {
                return testPayload(
                        "src/test/java/com/example/shop/generated/PromoDiscountPublicTest.java",
                        "src/test/java/com/example/shop/generated/PromoDiscountHiddenTest.java",
                        """
                                package com.example.shop.generated;

                                import com.example.shop.repository.OrderRepository;
                                import com.example.shop.repository.ProductRepository;
                                import com.example.shop.service.OrderService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.math.BigDecimal;
                                import static org.assertj.core.api.Assertions.*;

                                class PromoDiscountPublicTest {
                                    private final OrderService service = new OrderService(Mockito.mock(OrderRepository.class), Mockito.mock(ProductRepository.class));

                                    @Test void save10_appliesTenPercent() {
                                        assertThat(service.applyPromoDiscount(new BigDecimal("100.00"), "SAVE10")).isEqualByComparingTo("10.00");
                                    }

                                    @Test void save20_capsAtFifty() {
                                        assertThat(service.applyPromoDiscount(new BigDecimal("400.00"), "SAVE20")).isEqualByComparingTo("50.00");
                                    }

                                    @Test void negativeSubtotal_throws() {
                                        assertThatThrownBy(() -> service.applyPromoDiscount(new BigDecimal("-1.00"), "SAVE10"))
                                                .isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """,
                        """
                                package com.example.shop.generated;

                                import com.example.shop.repository.OrderRepository;
                                import com.example.shop.repository.ProductRepository;
                                import com.example.shop.service.OrderService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.math.BigDecimal;
                                import static org.assertj.core.api.Assertions.*;

                                class PromoDiscountHiddenTest {
                                    private final OrderService service = new OrderService(Mockito.mock(OrderRepository.class), Mockito.mock(ProductRepository.class));

                                    @Test void caseInsensitiveAndTrimmedCode_works() {
                                        assertThat(service.applyPromoDiscount(new BigDecimal("50.00"), " save20 ")).isEqualByComparingTo("10.00");
                                    }

                                    @Test void unknownOrBlankCode_returnsZero() {
                                        assertThat(service.applyPromoDiscount(new BigDecimal("50.00"), "NONE")).isEqualByComparingTo("0.00");
                                        assertThat(service.applyPromoDiscount(new BigDecimal("50.00"), null)).isEqualByComparingTo("0.00");
                                    }

                                    @Test void nullSubtotal_throws() {
                                        assertThatThrownBy(() -> service.applyPromoDiscount(null, "SAVE10"))
                                                .isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """);
            }
            if (prompt.contains("calculateCustomerSpend")) {
                return testPayload(
                        "src/test/java/com/example/shop/generated/CustomerSpendPublicTest.java",
                        "src/test/java/com/example/shop/generated/CustomerSpendHiddenTest.java",
                        """
                                package com.example.shop.generated;

                                import com.example.shop.entity.Order;
                                import com.example.shop.repository.OrderRepository;
                                import com.example.shop.repository.ProductRepository;
                                import com.example.shop.service.OrderService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.math.BigDecimal;
                                import java.util.List;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class CustomerSpendPublicTest {
                                    @Test void sumsOnlyCreatedOrders() {
                                        OrderRepository repo = Mockito.mock(OrderRepository.class);
                                        OrderService service = new OrderService(repo, Mockito.mock(ProductRepository.class));
                                        Order o1 = new Order(); o1.setTotalAmount(new BigDecimal("40.00"));
                                        Order o2 = new Order(); o2.setStatus(Order.Status.CANCELLED); o2.setTotalAmount(new BigDecimal("99.00"));
                                        when(repo.findByCustomerEmailIgnoreCase("a@b.com")).thenReturn(List.of(o1, o2));
                                        assertThat(service.calculateCustomerSpend("a@b.com")).isEqualByComparingTo("40.00");
                                    }

                                    @Test void blankEmail_throws() {
                                        OrderService service = new OrderService(Mockito.mock(OrderRepository.class), Mockito.mock(ProductRepository.class));
                                        assertThatThrownBy(() -> service.calculateCustomerSpend("  ")).isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """,
                        """
                                package com.example.shop.generated;

                                import com.example.shop.entity.Order;
                                import com.example.shop.repository.OrderRepository;
                                import com.example.shop.repository.ProductRepository;
                                import com.example.shop.service.OrderService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.math.BigDecimal;
                                import java.util.List;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class CustomerSpendHiddenTest {
                                    @Test void nullEmail_throws() {
                                        OrderService service = new OrderService(Mockito.mock(OrderRepository.class), Mockito.mock(ProductRepository.class));
                                        assertThatThrownBy(() -> service.calculateCustomerSpend(null)).isInstanceOf(IllegalArgumentException.class);
                                    }

                                    @Test void noOrders_returnsZero() {
                                        OrderRepository repo = Mockito.mock(OrderRepository.class);
                                        OrderService service = new OrderService(repo, Mockito.mock(ProductRepository.class));
                                        when(repo.findByCustomerEmailIgnoreCase("x@y.com")).thenReturn(List.of());
                                        assertThat(service.calculateCustomerSpend("x@y.com")).isEqualByComparingTo("0.00");
                                    }

                                    @Test void trimsEmailBeforeLookup() {
                                        OrderRepository repo = Mockito.mock(OrderRepository.class);
                                        OrderService service = new OrderService(repo, Mockito.mock(ProductRepository.class));
                                        Order o1 = new Order(); o1.setTotalAmount(new BigDecimal("12.50"));
                                        when(repo.findByCustomerEmailIgnoreCase("u@v.com")).thenReturn(List.of(o1));
                                        assertThat(service.calculateCustomerSpend(" u@v.com ")).isEqualByComparingTo("12.50");
                                    }
                                }
                                """);
            }
            if (prompt.contains("isLowStock")) {
                return testPayload(
                        "src/test/java/com/example/shop/generated/LowStockPublicTest.java",
                        "src/test/java/com/example/shop/generated/LowStockHiddenTest.java",
                        """
                                package com.example.shop.generated;

                                import com.example.shop.entity.Product;
                                import com.example.shop.repository.ProductRepository;
                                import com.example.shop.service.ProductService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.math.BigDecimal;
                                import java.util.Optional;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class LowStockPublicTest {
                                    @Test void atThreshold_returnsTrue() {
                                        ProductRepository repo = Mockito.mock(ProductRepository.class);
                                        ProductService service = new ProductService(repo);
                                        when(repo.findById(1L)).thenReturn(Optional.of(new Product("S1", "Item", new BigDecimal("5.00"), 3, "cat")));
                                        assertThat(service.isLowStock(1L, 3)).isTrue();
                                    }

                                    @Test void aboveThreshold_returnsFalse() {
                                        ProductRepository repo = Mockito.mock(ProductRepository.class);
                                        ProductService service = new ProductService(repo);
                                        when(repo.findById(1L)).thenReturn(Optional.of(new Product("S1", "Item", new BigDecimal("5.00"), 10, "cat")));
                                        assertThat(service.isLowStock(1L, 3)).isFalse();
                                    }

                                    @Test void negativeThreshold_throws() {
                                        ProductService service = new ProductService(Mockito.mock(ProductRepository.class));
                                        assertThatThrownBy(() -> service.isLowStock(1L, -1)).isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """,
                        """
                                package com.example.shop.generated;

                                import com.example.shop.entity.Product;
                                import com.example.shop.repository.ProductRepository;
                                import com.example.shop.service.ProductService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.math.BigDecimal;
                                import java.util.Optional;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class LowStockHiddenTest {
                                    @Test void zeroStockZeroThreshold_returnsTrue() {
                                        ProductRepository repo = Mockito.mock(ProductRepository.class);
                                        ProductService service = new ProductService(repo);
                                        when(repo.findById(1L)).thenReturn(Optional.of(new Product("S1", "Item", new BigDecimal("5.00"), 0, "cat")));
                                        assertThat(service.isLowStock(1L, 0)).isTrue();
                                    }

                                    @Test void missingProduct_throws() {
                                        ProductRepository repo = Mockito.mock(ProductRepository.class);
                                        ProductService service = new ProductService(repo);
                                        when(repo.findById(99L)).thenReturn(Optional.empty());
                                        assertThatThrownBy(() -> service.isLowStock(99L, 2)).isInstanceOf(IllegalArgumentException.class);
                                    }

                                    @Test void oneAboveThreshold_returnsFalse() {
                                        ProductRepository repo = Mockito.mock(ProductRepository.class);
                                        ProductService service = new ProductService(repo);
                                        when(repo.findById(1L)).thenReturn(Optional.of(new Product("S1", "Item", new BigDecimal("5.00"), 4, "cat")));
                                        assertThat(service.isLowStock(1L, 3)).isFalse();
                                    }
                                }
                                """);
            }
            return testPayload(
                    "src/test/java/com/example/shop/generated/InventoryValuePublicTest.java",
                    "src/test/java/com/example/shop/generated/InventoryValueHiddenTest.java",
                    """
                            package com.example.shop.generated;

                            import com.example.shop.entity.Product;
                            import com.example.shop.repository.ProductRepository;
                            import com.example.shop.service.ProductService;
                            import org.junit.jupiter.api.Test;
                            import org.mockito.Mockito;
                            import java.math.BigDecimal;
                            import java.util.List;
                            import static org.assertj.core.api.Assertions.*;
                            import static org.mockito.Mockito.when;

                            class InventoryValuePublicTest {
                                @Test void sumsPriceTimesStock() {
                                    ProductRepository repo = Mockito.mock(ProductRepository.class);
                                    ProductService service = new ProductService(repo);
                                    when(repo.findByCategoryIgnoreCase("books")).thenReturn(List.of(
                                            new Product("B1", "One", new BigDecimal("10.00"), 3, "books"),
                                            new Product("B2", "Two", new BigDecimal("5.50"), 2, "books")));
                                    assertThat(service.calculateInventoryValue("books")).isEqualByComparingTo("41.00");
                                }

                                @Test void emptyList_returnsZero() {
                                    ProductRepository repo = Mockito.mock(ProductRepository.class);
                                    ProductService service = new ProductService(repo);
                                    when(repo.findAll()).thenReturn(List.of());
                                    assertThat(service.calculateInventoryValue(null)).isEqualByComparingTo("0.00");
                                }
                            }
                            """,
                    """
                            package com.example.shop.generated;

                            import com.example.shop.entity.Product;
                            import com.example.shop.repository.ProductRepository;
                            import com.example.shop.service.ProductService;
                            import org.junit.jupiter.api.Test;
                            import org.mockito.Mockito;
                            import java.math.BigDecimal;
                            import java.util.List;
                            import static org.assertj.core.api.Assertions.*;
                            import static org.mockito.Mockito.when;

                            class InventoryValueHiddenTest {
                                @Test void zeroStockItemContributesZero() {
                                    ProductRepository repo = Mockito.mock(ProductRepository.class);
                                    ProductService service = new ProductService(repo);
                                    when(repo.findAll()).thenReturn(List.of(new Product("Z1", "Zero", new BigDecimal("99.00"), 0, "misc")));
                                    assertThat(service.calculateInventoryValue("  ")).isEqualByComparingTo("0.00");
                                }

                                @Test void trimsCategoryName() {
                                    ProductRepository repo = Mockito.mock(ProductRepository.class);
                                    ProductService service = new ProductService(repo);
                                    when(repo.findByCategoryIgnoreCase("tech")).thenReturn(List.of(new Product("T1", "Mouse", new BigDecimal("20.00"), 2, "tech")));
                                    assertThat(service.calculateInventoryValue(" tech ")).isEqualByComparingTo("40.00");
                                }

                                @Test void singleUnitDecimalPrecision() {
                                    ProductRepository repo = Mockito.mock(ProductRepository.class);
                                    ProductService service = new ProductService(repo);
                                    when(repo.findAll()).thenReturn(List.of(new Product("D1", "Pen", new BigDecimal("1.25"), 3, "office")));
                                    assertThat(service.calculateInventoryValue(null)).isEqualByComparingTo("3.75");
                                }
                            }
                            """);
        }
        if (domain.equals("library")) {
            if (prompt.contains("countAvailableCopiesByAuthor")) {
                return testPayload(
                        "src/test/java/com/example/library/generated/AuthorAvailabilityPublicTest.java",
                        "src/test/java/com/example/library/generated/AuthorAvailabilityHiddenTest.java",
                        """
                                package com.example.library.generated;

                                import com.example.library.entity.Book;
                                import com.example.library.repository.BookRepository;
                                import com.example.library.service.BookService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.util.List;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class AuthorAvailabilityPublicTest {
                                    @Test void sumsAvailableCopiesForAuthor() {
                                        BookRepository repo = Mockito.mock(BookRepository.class);
                                        BookService service = new BookService(repo);
                                        Book b1 = new Book("1", "Clean Code", "Martin", 3);
                                        Book b2 = new Book("2", "Clean Arch", "Martin", 2);
                                        b2.setAvailableCopies(1);
                                        when(repo.findByAuthorContainingIgnoreCase("Martin")).thenReturn(List.of(b1, b2));
                                        assertThat(service.countAvailableCopiesByAuthor("Martin")).isEqualTo(4);
                                    }

                                    @Test void unknownAuthor_returnsZero() {
                                        BookRepository repo = Mockito.mock(BookRepository.class);
                                        BookService service = new BookService(repo);
                                        when(repo.findByAuthorContainingIgnoreCase("None")).thenReturn(List.of());
                                        assertThat(service.countAvailableCopiesByAuthor("None")).isZero();
                                    }
                                }
                                """,
                        """
                                package com.example.library.generated;

                                import com.example.library.entity.Book;
                                import com.example.library.repository.BookRepository;
                                import com.example.library.service.BookService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.util.List;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class AuthorAvailabilityHiddenTest {
                                    @Test void zeroAvailableCopiesBook_returnsZero() {
                                        BookRepository repo = Mockito.mock(BookRepository.class);
                                        BookService service = new BookService(repo);
                                        Book b1 = new Book("1", "Rare", "Martin", 2);
                                        b1.setAvailableCopies(0);
                                        when(repo.findByAuthorContainingIgnoreCase("Martin")).thenReturn(List.of(b1));
                                        assertThat(service.countAvailableCopiesByAuthor("Martin")).isZero();
                                    }

                                    @Test void nullAuthor_sumsAllBooks() {
                                        BookRepository repo = Mockito.mock(BookRepository.class);
                                        BookService service = new BookService(repo);
                                        when(repo.findAll()).thenReturn(List.of(new Book("1", "T", "A", 5)));
                                        assertThat(service.countAvailableCopiesByAuthor(null)).isEqualTo(5);
                                    }

                                    @Test void trimsAuthorQuery() {
                                        BookRepository repo = Mockito.mock(BookRepository.class);
                                        BookService service = new BookService(repo);
                                        when(repo.findByAuthorContainingIgnoreCase("Bloch")).thenReturn(List.of(new Book("1", "Java", "Bloch", 2)));
                                        assertThat(service.countAvailableCopiesByAuthor(" Bloch ")).isEqualTo(2);
                                    }
                                }
                                """);
            }
            if (prompt.contains("renewLoan")) {
                return testPayload(
                        "src/test/java/com/example/library/generated/RenewLoanPublicTest.java",
                        "src/test/java/com/example/library/generated/RenewLoanHiddenTest.java",
                        """
                                package com.example.library.generated;

                                import com.example.library.entity.Loan;
                                import com.example.library.repository.BookRepository;
                                import com.example.library.repository.LoanRepository;
                                import com.example.library.repository.MemberRepository;
                                import com.example.library.service.LoanService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.time.LocalDate;
                                import java.util.Optional;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.ArgumentMatchers.any;
                                import static org.mockito.Mockito.when;

                                class RenewLoanPublicTest {
                                    @Test void extendsActiveLoanDueDate() {
                                        LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                        LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                        Loan loan = new Loan();
                                        loan.setDueDate(LocalDate.of(2026, 11, 15));
                                        when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                        when(loanRepo.save(any())).thenAnswer(i -> i.getArgument(0));
                                        assertThat(service.renewLoan(1L, 7).getDueDate()).isEqualTo(LocalDate.of(2026, 11, 22));
                                    }

                                    @Test void returnedLoan_throwsConflict() {
                                        LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                        LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                        Loan loan = new Loan();
                                        loan.setStatus(Loan.Status.RETURNED);
                                        when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                        assertThatThrownBy(() -> service.renewLoan(1L, 5)).isInstanceOf(IllegalStateException.class);
                                    }

                                    @Test void invalidDays_throwsBadRequest() {
                                        LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                        Loan loan = new Loan();
                                        loan.setDueDate(LocalDate.of(2026, 11, 15));
                                        when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                        LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                        assertThatThrownBy(() -> service.renewLoan(1L, 0)).isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """,
                        """
                                package com.example.library.generated;

                                import com.example.library.entity.Loan;
                                import com.example.library.repository.BookRepository;
                                import com.example.library.repository.LoanRepository;
                                import com.example.library.repository.MemberRepository;
                                import com.example.library.service.LoanService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.time.LocalDate;
                                import java.util.Optional;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.ArgumentMatchers.any;
                                import static org.mockito.Mockito.when;

                                class RenewLoanHiddenTest {
                                    @Test void moreThan14Days_throws() {
                                        LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                        Loan loan = new Loan();
                                        loan.setDueDate(LocalDate.of(2026, 11, 15));
                                        when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                        LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                        assertThatThrownBy(() -> service.renewLoan(1L, 15)).isInstanceOf(IllegalArgumentException.class);
                                    }

                                    @Test void exactly14Days_succeeds() {
                                        LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                        LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                        Loan loan = new Loan();
                                        loan.setDueDate(LocalDate.of(2026, 11, 1));
                                        when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                        when(loanRepo.save(any())).thenAnswer(i -> i.getArgument(0));
                                        assertThat(service.renewLoan(1L, 14).getDueDate()).isEqualTo(LocalDate.of(2026, 11, 15));
                                    }

                                    @Test void missingLoan_throws() {
                                        LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                        LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                        when(loanRepo.findById(88L)).thenReturn(Optional.empty());
                                        assertThatThrownBy(() -> service.renewLoan(88L, 3)).isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """);
            }
            return testPayload(
                    "src/test/java/com/example/library/generated/AccruedFeePublicTest.java",
                    "src/test/java/com/example/library/generated/AccruedFeeHiddenTest.java",
                    """
                            package com.example.library.generated;

                            import com.example.library.entity.Loan;
                            import com.example.library.repository.BookRepository;
                            import com.example.library.repository.LoanRepository;
                            import com.example.library.repository.MemberRepository;
                            import com.example.library.service.LoanService;
                            import org.junit.jupiter.api.Test;
                            import org.mockito.Mockito;
                            import java.time.LocalDate;
                            import java.util.Optional;
                            import static org.assertj.core.api.Assertions.*;
                            import static org.mockito.Mockito.when;

                            class AccruedFeePublicTest {
                                @Test void onTime_returnsZero() {
                                    LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                    LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                    Loan loan = new Loan(); loan.setDueDate(LocalDate.of(2026, 11, 10));
                                    when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                    assertThat(service.estimateAccruedFee(1L, LocalDate.of(2026, 11, 10))).isEqualByComparingTo("0.00");
                                }

                                @Test void overdue_multipliesDailyFee() {
                                    LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                    LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                    Loan loan = new Loan(); loan.setDueDate(LocalDate.of(2026, 11, 10));
                                    when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                    assertThat(service.estimateAccruedFee(1L, LocalDate.of(2026, 11, 14))).isEqualByComparingTo("6.00");
                                }

                                @Test void nullDate_throws() {
                                    LoanService service = new LoanService(Mockito.mock(LoanRepository.class), Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                    assertThatThrownBy(() -> service.estimateAccruedFee(1L, null)).isInstanceOf(IllegalArgumentException.class);
                                }
                            }
                            """,
                    """
                            package com.example.library.generated;

                            import com.example.library.entity.Loan;
                            import com.example.library.repository.BookRepository;
                            import com.example.library.repository.LoanRepository;
                            import com.example.library.repository.MemberRepository;
                            import com.example.library.service.LoanService;
                            import org.junit.jupiter.api.Test;
                            import org.mockito.Mockito;
                            import java.math.BigDecimal;
                            import java.time.LocalDate;
                            import java.util.Optional;
                            import static org.assertj.core.api.Assertions.*;
                            import static org.mockito.Mockito.when;

                            class AccruedFeeHiddenTest {
                                @Test void beforeDueDate_returnsZero() {
                                    LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                    LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                    Loan loan = new Loan(); loan.setDueDate(LocalDate.of(2026, 11, 10));
                                    when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                    assertThat(service.estimateAccruedFee(1L, LocalDate.of(2026, 11, 5))).isEqualByComparingTo("0.00");
                                }

                                @Test void alreadyReturnedLoan_returnsStoredLateFee() {
                                    LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                    LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                    Loan loan = new Loan();
                                    loan.setStatus(Loan.Status.RETURNED);
                                    loan.setLateFee(new BigDecimal("3.00"));
                                    when(loanRepo.findById(1L)).thenReturn(Optional.of(loan));
                                    assertThat(service.estimateAccruedFee(1L, LocalDate.of(2026, 11, 25))).isEqualByComparingTo("3.00");
                                }

                                @Test void missingLoan_throws() {
                                    LoanRepository loanRepo = Mockito.mock(LoanRepository.class);
                                    LoanService service = new LoanService(loanRepo, Mockito.mock(BookRepository.class), Mockito.mock(MemberRepository.class));
                                    when(loanRepo.findById(404L)).thenReturn(Optional.empty());
                                    assertThatThrownBy(() -> service.estimateAccruedFee(404L, LocalDate.now())).isInstanceOf(IllegalArgumentException.class);
                                }
                            }
                            """);
        }
        if (domain.equals("tasks")) {
            if (prompt.contains("findByCodePrefix")) {
                return testPayload(
                        "src/test/java/com/example/tasks/generated/BoardPrefixPublicTest.java",
                        "src/test/java/com/example/tasks/generated/BoardPrefixHiddenTest.java",
                        """
                                package com.example.tasks.generated;

                                import com.example.tasks.entity.ProjectBoard;
                                import com.example.tasks.repository.ProjectBoardRepository;
                                import com.example.tasks.service.ProjectBoardService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.util.List;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class BoardPrefixPublicTest {
                                    @Test void matchesCaseInsensitively() {
                                        ProjectBoardRepository repo = Mockito.mock(ProjectBoardRepository.class);
                                        ProjectBoardService service = new ProjectBoardService(repo);
                                        when(repo.findAll()).thenReturn(List.of(new ProjectBoard("ENG-1", "Eng"), new ProjectBoard("OPS-1", "Ops")));
                                        assertThat(service.findByCodePrefix("eng")).hasSize(1);
                                    }

                                    @Test void blankPrefix_throws() {
                                        ProjectBoardService service = new ProjectBoardService(Mockito.mock(ProjectBoardRepository.class));
                                        assertThatThrownBy(() -> service.findByCodePrefix("  ")).isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """,
                        """
                                package com.example.tasks.generated;

                                import com.example.tasks.entity.ProjectBoard;
                                import com.example.tasks.repository.ProjectBoardRepository;
                                import com.example.tasks.service.ProjectBoardService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.util.List;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.Mockito.when;

                                class BoardPrefixHiddenTest {
                                    @Test void nullPrefix_throws() {
                                        ProjectBoardService service = new ProjectBoardService(Mockito.mock(ProjectBoardRepository.class));
                                        assertThatThrownBy(() -> service.findByCodePrefix(null)).isInstanceOf(IllegalArgumentException.class);
                                    }

                                    @Test void trimsWhitespace() {
                                        ProjectBoardRepository repo = Mockito.mock(ProjectBoardRepository.class);
                                        ProjectBoardService service = new ProjectBoardService(repo);
                                        when(repo.findAll()).thenReturn(List.of(new ProjectBoard("CORE-1", "Core")));
                                        assertThat(service.findByCodePrefix(" core ")).hasSize(1);
                                    }

                                    @Test void noMatch_returnsEmpty() {
                                        ProjectBoardRepository repo = Mockito.mock(ProjectBoardRepository.class);
                                        ProjectBoardService service = new ProjectBoardService(repo);
                                        when(repo.findAll()).thenReturn(List.of(new ProjectBoard("ENG-1", "Eng")));
                                        assertThat(service.findByCodePrefix("FIN")).isEmpty();
                                    }
                                }
                                """);
            }
            if (prompt.contains("assignTask")) {
                return testPayload(
                        "src/test/java/com/example/tasks/generated/AssignTaskPublicTest.java",
                        "src/test/java/com/example/tasks/generated/AssignTaskHiddenTest.java",
                        """
                                package com.example.tasks.generated;

                                import com.example.tasks.entity.TaskItem;
                                import com.example.tasks.repository.ProjectBoardRepository;
                                import com.example.tasks.repository.TaskCommentRepository;
                                import com.example.tasks.repository.TaskItemRepository;
                                import com.example.tasks.service.TaskItemService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.util.Optional;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.ArgumentMatchers.any;
                                import static org.mockito.Mockito.when;

                                class AssignTaskPublicTest {
                                    @Test void trimsAndAssignsTask() {
                                        TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                        TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                        TaskItem item = new TaskItem();
                                        when(repo.findById(1L)).thenReturn(Optional.of(item));
                                        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
                                        assertThat(service.assignTask(1L, " bob ").getAssignee()).isEqualTo("bob");
                                    }

                                    @Test void doneTask_throwsConflict() {
                                        TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                        TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                        TaskItem item = new TaskItem(); item.setStatus(TaskItem.Status.DONE);
                                        when(repo.findById(1L)).thenReturn(Optional.of(item));
                                        assertThatThrownBy(() -> service.assignTask(1L, "bob")).isInstanceOf(IllegalStateException.class);
                                    }

                                    @Test void blankAssignee_throws() {
                                        TaskItemService service = new TaskItemService(Mockito.mock(TaskItemRepository.class), Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                        assertThatThrownBy(() -> service.assignTask(1L, "  ")).isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """,
                        """
                                package com.example.tasks.generated;

                                import com.example.tasks.entity.TaskItem;
                                import com.example.tasks.repository.ProjectBoardRepository;
                                import com.example.tasks.repository.TaskCommentRepository;
                                import com.example.tasks.repository.TaskItemRepository;
                                import com.example.tasks.service.TaskItemService;
                                import org.junit.jupiter.api.Test;
                                import org.mockito.Mockito;
                                import java.util.Optional;
                                import static org.assertj.core.api.Assertions.*;
                                import static org.mockito.ArgumentMatchers.any;
                                import static org.mockito.Mockito.when;

                                class AssignTaskHiddenTest {
                                    @Test void nullAssignee_throws() {
                                        TaskItemService service = new TaskItemService(Mockito.mock(TaskItemRepository.class), Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                        assertThatThrownBy(() -> service.assignTask(1L, null)).isInstanceOf(IllegalArgumentException.class);
                                    }

                                    @Test void inProgressTask_canBeReassigned() {
                                        TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                        TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                        TaskItem item = new TaskItem(); item.setStatus(TaskItem.Status.IN_PROGRESS);
                                        when(repo.findById(1L)).thenReturn(Optional.of(item));
                                        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
                                        assertThat(service.assignTask(1L, "alice").getAssignee()).isEqualTo("alice");
                                    }

                                    @Test void missingTask_throwsNotFound() {
                                        TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                        TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                        when(repo.findById(99L)).thenReturn(Optional.empty());
                                        assertThatThrownBy(() -> service.assignTask(99L, "alice")).isInstanceOf(IllegalArgumentException.class);
                                    }
                                }
                                """);
            }
            return testPayload(
                    "src/test/java/com/example/tasks/generated/CompletionPercentPublicTest.java",
                    "src/test/java/com/example/tasks/generated/CompletionPercentHiddenTest.java",
                    """
                            package com.example.tasks.generated;

                            import com.example.tasks.entity.TaskItem;
                            import com.example.tasks.repository.ProjectBoardRepository;
                            import com.example.tasks.repository.TaskCommentRepository;
                            import com.example.tasks.repository.TaskItemRepository;
                            import com.example.tasks.service.TaskItemService;
                            import org.junit.jupiter.api.Test;
                            import org.mockito.Mockito;
                            import java.util.List;
                            import static org.assertj.core.api.Assertions.*;
                            import static org.mockito.Mockito.when;

                            class CompletionPercentPublicTest {
                                @Test void calculatesPercentFromDoneStoryPoints() {
                                    TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                    TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                    TaskItem t1 = new TaskItem(); t1.setStoryPoints(3); t1.setStatus(TaskItem.Status.DONE);
                                    TaskItem t2 = new TaskItem(); t2.setStoryPoints(1); t2.setStatus(TaskItem.Status.TODO);
                                    when(repo.findByBoardId(1L)).thenReturn(List.of(t1, t2));
                                    assertThat(service.calculateCompletionPercent(1L)).isEqualTo(75.0);
                                }

                                @Test void emptyBoard_returnsZero() {
                                    TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                    TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                    when(repo.findByBoardId(1L)).thenReturn(List.of());
                                    assertThat(service.calculateCompletionPercent(1L)).isEqualTo(0.0);
                                }
                            }
                            """,
                    """
                            package com.example.tasks.generated;

                            import com.example.tasks.entity.TaskItem;
                            import com.example.tasks.repository.ProjectBoardRepository;
                            import com.example.tasks.repository.TaskCommentRepository;
                            import com.example.tasks.repository.TaskItemRepository;
                            import com.example.tasks.service.TaskItemService;
                            import org.junit.jupiter.api.Test;
                            import org.mockito.Mockito;
                            import java.util.List;
                            import static org.assertj.core.api.Assertions.*;
                            import static org.mockito.Mockito.when;

                            class CompletionPercentHiddenTest {
                                @Test void allDone_returns100() {
                                    TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                    TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                    TaskItem t1 = new TaskItem(); t1.setStoryPoints(5); t1.setStatus(TaskItem.Status.DONE);
                                    when(repo.findByBoardId(1L)).thenReturn(List.of(t1));
                                    assertThat(service.calculateCompletionPercent(1L)).isEqualTo(100.0);
                                }

                                @Test void noneDone_returnsZero() {
                                    TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                    TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                    TaskItem t1 = new TaskItem(); t1.setStoryPoints(5); t1.setStatus(TaskItem.Status.IN_PROGRESS);
                                    when(repo.findByBoardId(1L)).thenReturn(List.of(t1));
                                    assertThat(service.calculateCompletionPercent(1L)).isEqualTo(0.0);
                                }

                                @Test void roundsToTwoDecimals() {
                                    TaskItemRepository repo = Mockito.mock(TaskItemRepository.class);
                                    TaskItemService service = new TaskItemService(repo, Mockito.mock(ProjectBoardRepository.class), Mockito.mock(TaskCommentRepository.class));
                                    TaskItem t1 = new TaskItem(); t1.setStoryPoints(1); t1.setStatus(TaskItem.Status.DONE);
                                    TaskItem t2 = new TaskItem(); t2.setStoryPoints(2); t2.setStatus(TaskItem.Status.TODO);
                                    when(repo.findByBoardId(1L)).thenReturn(List.of(t1, t2));
                                    assertThat(service.calculateCompletionPercent(1L)).isEqualTo(33.33);
                                }
                            }
                            """);
        }
        if (domain.equals("python_calc")) {
            return testPayload(
                    "tests/test_discount_public.py",
                    "tests/test_discount_hidden.py",
                    """
                            import pytest
                            from billing.calculator import apply_discount


                            def test_save10_discount():
                                assert apply_discount(100.0, "SAVE10") == 90.0


                            def test_flat5_discount():
                                assert apply_discount(20.0, "FLAT5") == 15.0


                            def test_negative_subtotal_raises():
                                with pytest.raises(ValueError):
                                    apply_discount(-5.0, "SAVE10")
                            """,
                    """
                            from billing.calculator import apply_discount


                            def test_flat5_floors_at_zero():
                                assert apply_discount(3.0, "FLAT5") == 0.0


                            def test_unknown_code_returns_original():
                                assert apply_discount(42.5, "UNKNOWN") == 42.5


                            def test_case_insensitive_code():
                                assert apply_discount(50.0, " save10 ") == 45.0
                            """);
        }
        return testPayload(
                "src/test/java/com/malicious/GreeterPublicTest.java",
                "src/test/java/com/malicious/GreeterHiddenTest.java",
                """
                        package com.malicious;

                        import org.junit.jupiter.api.Test;
                        import static org.junit.jupiter.api.Assertions.*;

                        class GreeterPublicTest {
                            @Test void greetFormal_works() {
                                assertEquals("Good day, Ada", new Greeter().greetFormal("Ada"));
                            }

                            @Test void greetFormal_blankThrows() {
                                assertThrows(IllegalArgumentException.class, () -> new Greeter().greetFormal(" "));
                            }
                        }
                        """,
                """
                        package com.malicious;

                        import org.junit.jupiter.api.Test;
                        import static org.junit.jupiter.api.Assertions.*;

                        class GreeterHiddenTest {
                            @Test void greetFormal_trimsName() {
                                assertEquals("Good day, Bob", new Greeter().greetFormal(" Bob "));
                            }

                            @Test void greetFormal_nullThrows() {
                                assertThrows(IllegalArgumentException.class, () -> new Greeter().greetFormal(null));
                            }

                            @Test void greetFormal_preservesRegularGreet() {
                                assertEquals("Hello, world", new Greeter().greet(null));
                            }
                        }
                        """);
    }

    private String filePatch(String path, String content) throws Exception {
        return mapper.writeValueAsString(Map.of(
                "files", Map.of(path, content),
                "summary", "Implemented requested task cleanly in " + path));
    }

    private String testPayload(String pubPath, String hidPath, String pubCode, String hidCode) throws Exception {
        return mapper.writeValueAsString(Map.of(
                "publicTests", List.of(Map.of("path", pubPath, "criterion", "AC-1..AC-N", "content", pubCode)),
                "hiddenTests", List.of(
                        Map.of("path", hidPath, "edgeCase", "Boundary and null/error handling cases (3+ tests)",
                                "content", hidCode))));
    }

    private static String appendMethod(String baseClass, String methodBody) {
        int end = baseClass.lastIndexOf('}');
        return baseClass.substring(0, end) + "\n" + methodBody + "\n}\n";
    }

    private static String shopOrderServicePromoOnly() {
        return appendMethod(shopOrderServiceBase(),
                """
                        public BigDecimal applyPromoDiscount(BigDecimal subtotal, String promoCode) {
                            if (subtotal == null || subtotal.compareTo(BigDecimal.ZERO) < 0) {
                                throw new IllegalArgumentException("Subtotal must be non-negative");
                            }
                            if (promoCode == null || promoCode.isBlank()) {
                                return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                            }
                            String code = promoCode.trim().toUpperCase();
                            if ("SAVE10".equals(code)) {
                                return subtotal.multiply(new BigDecimal("0.10")).setScale(2, RoundingMode.HALF_UP);
                            }
                            if ("SAVE20".equals(code)) {
                                BigDecimal discount = subtotal.multiply(new BigDecimal("0.20")).setScale(2, RoundingMode.HALF_UP);
                                BigDecimal cap = new BigDecimal("50.00");
                                return discount.compareTo(cap) > 0 ? cap : discount;
                            }
                            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                        }""");
    }

    private static String shopOrderServiceSpendOnly() {
        return appendMethod(shopOrderServiceBase(), """
                public BigDecimal calculateCustomerSpend(String customerEmail) {
                    if (customerEmail == null || customerEmail.isBlank()) {
                        throw new IllegalArgumentException("Customer email is required");
                    }
                    return orderRepository.findByCustomerEmailIgnoreCase(customerEmail.trim()).stream()
                            .filter(o -> o.getStatus() == Order.Status.CREATED)
                            .map(Order::getTotalAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .setScale(2, RoundingMode.HALF_UP);
                }""");
    }

    private static String shopOrderServiceBase() {
        return """
                package com.example.shop.service;

                import com.example.shop.entity.Order;
                import com.example.shop.entity.OrderItem;
                import com.example.shop.entity.Product;
                import com.example.shop.repository.OrderRepository;
                import com.example.shop.repository.ProductRepository;
                import org.springframework.stereotype.Service;
                import org.springframework.transaction.annotation.Transactional;
                import java.math.BigDecimal;
                import java.math.RoundingMode;
                import java.util.List;

                @Service
                public class OrderService {
                    public static final BigDecimal TAX_RATE = new BigDecimal("0.08");

                    public record OrderLineRequest(Long productId, int quantity) {}

                    private final OrderRepository orderRepository;
                    private final ProductRepository productRepository;

                    public OrderService(OrderRepository orderRepository, ProductRepository productRepository) {
                        this.orderRepository = orderRepository;
                        this.productRepository = productRepository;
                    }

                    @Transactional
                    public Order placeOrder(String customerEmail, List<OrderLineRequest> lines) {
                        if (customerEmail == null || customerEmail.isBlank()) {
                            throw new IllegalArgumentException("Customer email is required");
                        }
                        if (lines == null || lines.isEmpty()) {
                            throw new IllegalArgumentException("Order must contain at least one item");
                        }
                        Order order = new Order();
                        order.setCustomerEmail(customerEmail.trim());

                        BigDecimal subtotal = BigDecimal.ZERO;
                        for (OrderLineRequest line : lines) {
                            if (line.quantity() <= 0) {
                                throw new IllegalArgumentException("Quantity must be positive");
                            }
                            Product product = productRepository.findById(line.productId())
                                    .orElseThrow(() -> new IllegalArgumentException("Product not found: " + line.productId()));
                            if (product.getStockQuantity() < line.quantity()) {
                                throw new IllegalStateException("Insufficient stock for SKU: " + product.getSku());
                            }
                            product.setStockQuantity(product.getStockQuantity() - line.quantity());
                            productRepository.save(product);

                            OrderItem item = new OrderItem();
                            item.setOrder(order);
                            item.setProductId(product.getId());
                            item.setSku(product.getSku());
                            item.setQuantity(line.quantity());
                            item.setUnitPrice(product.getPrice());
                            order.getItems().add(item);

                            subtotal = subtotal.add(product.getPrice().multiply(BigDecimal.valueOf(line.quantity())));
                        }

                        BigDecimal tax = subtotal.multiply(TAX_RATE).setScale(2, RoundingMode.HALF_UP);
                        order.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
                        order.setTaxAmount(tax);
                        order.setTotalAmount(subtotal.add(tax).setScale(2, RoundingMode.HALF_UP));
                        return orderRepository.save(order);
                    }

                    public Order getById(Long id) {
                        return orderRepository.findById(id)
                                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
                    }

                    public List<Order> findByCustomer(String email) {
                        return orderRepository.findByCustomerEmailIgnoreCase(email);
                    }

                    @Transactional
                    public Order cancelOrder(Long id) {
                        Order order = getById(id);
                        if (order.getStatus() == Order.Status.CANCELLED) {
                            throw new IllegalStateException("Order already cancelled: " + id);
                        }
                        for (OrderItem item : order.getItems()) {
                            productRepository.findById(item.getProductId()).ifPresent(p -> {
                                p.setStockQuantity(p.getStockQuantity() + item.getQuantity());
                                productRepository.save(p);
                            });
                        }
                        order.setStatus(Order.Status.CANCELLED);
                        return orderRepository.save(order);
                    }
                }
                """;
    }

    private static String shopProductServiceLowStockOnly() {
        return appendMethod(shopProductServiceBase(), """
                public boolean isLowStock(Long productId, int threshold) {
                    if (threshold < 0) {
                        throw new IllegalArgumentException("Threshold must be non-negative");
                    }
                    return getById(productId).getStockQuantity() <= threshold;
                }""");
    }

    private static String shopProductServiceInventoryOnly() {
        return appendMethod(shopProductServiceBase(), """
                public BigDecimal calculateInventoryValue(String category) {
                    return findAll(category).stream()
                            .map(p -> p.getPrice().multiply(BigDecimal.valueOf(p.getStockQuantity())))
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .setScale(2, RoundingMode.HALF_UP);
                }""");
    }

    private static String shopProductServiceBase() {
        return """
                package com.example.shop.service;

                import com.example.shop.entity.Product;
                import com.example.shop.repository.ProductRepository;
                import org.springframework.stereotype.Service;
                import org.springframework.transaction.annotation.Transactional;
                import java.math.BigDecimal;
                import java.math.RoundingMode;
                import java.util.List;

                @Service
                public class ProductService {
                    private final ProductRepository productRepository;

                    public ProductService(ProductRepository productRepository) {
                        this.productRepository = productRepository;
                    }

                    public List<Product> findAll(String category) {
                        if (category != null && !category.isBlank()) {
                            return productRepository.findByCategoryIgnoreCase(category.trim());
                        }
                        return productRepository.findAll();
                    }

                    public Product getById(Long id) {
                        return productRepository.findById(id)
                                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + id));
                    }

                    @Transactional
                    public Product create(Product product) {
                        if (productRepository.findBySku(product.getSku()).isPresent()) {
                            throw new IllegalStateException("Duplicate SKU: " + product.getSku());
                        }
                        return productRepository.save(product);
                    }

                    @Transactional
                    public Product adjustStock(Long id, int delta) {
                        Product product = getById(id);
                        int updated = product.getStockQuantity() + delta;
                        if (updated < 0) {
                            throw new IllegalStateException("Insufficient stock for product " + id);
                        }
                        product.setStockQuantity(updated);
                        return productRepository.save(product);
                    }
                }
                """;
    }

    private static String libraryLoanServiceRenewOnly() {
        return appendMethod(libraryLoanServiceBase(), """
                @Transactional
                public Loan renewLoan(Long loanId, int extraDays) {
                    if (extraDays <= 0 || extraDays > 14) {
                        throw new IllegalArgumentException("Renewal days must be between 1 and 14");
                    }
                    Loan loan = loanRepository.findById(loanId)
                            .orElseThrow(() -> new IllegalArgumentException("Loan not found: " + loanId));
                    if (loan.getStatus() == Loan.Status.RETURNED) {
                        throw new IllegalStateException("Cannot renew returned loan: " + loanId);
                    }
                    loan.setDueDate(loan.getDueDate().plusDays(extraDays));
                    return loanRepository.save(loan);
                }""");
    }

    private static String libraryLoanServiceFeeOnly() {
        return appendMethod(libraryLoanServiceBase(), """
                public BigDecimal estimateAccruedFee(Long loanId, LocalDate asOfDate) {
                    if (asOfDate == null) {
                        throw new IllegalArgumentException("asOfDate is required");
                    }
                    Loan loan = loanRepository.findById(loanId)
                            .orElseThrow(() -> new IllegalArgumentException("Loan not found: " + loanId));
                    if (loan.getStatus() == Loan.Status.RETURNED) {
                        return loan.getLateFee().setScale(2, RoundingMode.HALF_UP);
                    }
                    long overdueDays = ChronoUnit.DAYS.between(loan.getDueDate(), asOfDate);
                    if (overdueDays <= 0) {
                        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                    }
                    return DAILY_LATE_FEE.multiply(BigDecimal.valueOf(overdueDays)).setScale(2, RoundingMode.HALF_UP);
                }""");
    }

    private static String libraryLoanServiceBase() {
        return """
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
                import java.math.RoundingMode;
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
                """;
    }

    private static String libraryBookServiceEnhanced() {
        return """
                package com.example.library.service;

                import com.example.library.entity.Book;
                import com.example.library.repository.BookRepository;
                import org.springframework.stereotype.Service;
                import org.springframework.transaction.annotation.Transactional;
                import java.util.List;

                @Service
                public class BookService {
                    private final BookRepository bookRepository;

                    public BookService(BookRepository bookRepository) {
                        this.bookRepository = bookRepository;
                    }

                    public List<Book> list(String author) {
                        if (author != null && !author.isBlank()) {
                            return bookRepository.findByAuthorContainingIgnoreCase(author.trim());
                        }
                        return bookRepository.findAll();
                    }

                    public Book getById(Long id) {
                        return bookRepository.findById(id)
                                .orElseThrow(() -> new IllegalArgumentException("Book not found: " + id));
                    }

                    @Transactional
                    public Book addBook(Book book) {
                        if (bookRepository.findByIsbn(book.getIsbn()).isPresent()) {
                            throw new IllegalStateException("Duplicate ISBN: " + book.getIsbn());
                        }
                        book.setAvailableCopies(book.getTotalCopies());
                        return bookRepository.save(book);
                    }

                    public int countAvailableCopiesByAuthor(String author) {
                        return list(author).stream().mapToInt(Book::getAvailableCopies).sum();
                    }
                }
                """;
    }

    private static String taskItemServiceCompletionOnly() {
        return appendMethod(taskItemServiceBase(), """
                public double calculateCompletionPercent(Long boardId) {
                    List<TaskItem> all = listByBoard(boardId, null);
                    if (all.isEmpty()) {
                        return 0.0;
                    }
                    int total = all.stream().mapToInt(TaskItem::getStoryPoints).sum();
                    if (total == 0) {
                        return 0.0;
                    }
                    int done = all.stream()
                            .filter(t -> t.getStatus() == TaskItem.Status.DONE)
                            .mapToInt(TaskItem::getStoryPoints)
                            .sum();
                    return Math.round((done * 100.0 / total) * 100.0) / 100.0;
                }""");
    }

    private static String taskItemServiceAssignOnly() {
        return appendMethod(taskItemServiceBase(), """
                @Transactional
                public TaskItem assignTask(Long taskId, String assignee) {
                    if (assignee == null || assignee.isBlank()) {
                        throw new IllegalArgumentException("Assignee is required");
                    }
                    TaskItem item = getById(taskId);
                    if (item.getStatus() == TaskItem.Status.DONE) {
                        throw new IllegalStateException("Cannot reassign DONE task: " + taskId);
                    }
                    item.setAssignee(assignee.trim());
                    return taskItemRepository.save(item);
                }""");
    }

    private static String taskItemServiceBase() {
        return """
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
                """;
    }

    private static String taskBoardServiceEnhanced() {
        return """
                package com.example.tasks.service;

                import com.example.tasks.entity.ProjectBoard;
                import com.example.tasks.repository.ProjectBoardRepository;
                import org.springframework.stereotype.Service;
                import org.springframework.transaction.annotation.Transactional;
                import java.util.List;

                @Service
                public class ProjectBoardService {
                    private final ProjectBoardRepository boardRepository;

                    public ProjectBoardService(ProjectBoardRepository boardRepository) {
                        this.boardRepository = boardRepository;
                    }

                    public List<ProjectBoard> listAll() {
                        return boardRepository.findAll();
                    }

                    public ProjectBoard getById(Long id) {
                        return boardRepository.findById(id)
                                .orElseThrow(() -> new IllegalArgumentException("Board not found: " + id));
                    }

                    @Transactional
                    public ProjectBoard create(ProjectBoard board) {
                        if (boardRepository.findByCodeIgnoreCase(board.getCode()).isPresent()) {
                            throw new IllegalStateException("Duplicate board code: " + board.getCode());
                        }
                        return boardRepository.save(board);
                    }

                    public List<ProjectBoard> findByCodePrefix(String prefix) {
                        if (prefix == null || prefix.isBlank()) {
                            throw new IllegalArgumentException("Prefix is required");
                        }
                        String norm = prefix.trim().toUpperCase();
                        return boardRepository.findAll().stream()
                                .filter(b -> b.getCode().toUpperCase().startsWith(norm))
                                .toList();
                    }
                }
                """;
    }
}
