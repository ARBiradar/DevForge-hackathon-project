package com.example.shop.service;

import com.example.shop.entity.Order;
import com.example.shop.entity.OrderItem;
import com.example.shop.entity.Product;
import com.example.shop.repository.OrderRepository;
import com.example.shop.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock private OrderRepository orderRepository;
    @Mock private ProductRepository productRepository;
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(orderRepository, productRepository);
    }

    @Test
    void placeOrder_calculatesSubtotalTaxAndTotal() {
        Product p = new Product("SKU-1", "Keyboard", new BigDecimal("100.00"), 10, "tech");
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Order order = orderService.placeOrder("a@b.com", List.of(new OrderService.OrderLineRequest(1L, 2)));
        assertThat(order.getSubtotal()).isEqualByComparingTo("200.00");
        assertThat(order.getTaxAmount()).isEqualByComparingTo("16.00");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("216.00");
        assertThat(p.getStockQuantity()).isEqualTo(8);
    }

    @Test
    void placeOrder_trimsEmail() {
        Product p = new Product("SKU-1", "Mouse", new BigDecimal("25.00"), 5, "tech");
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Order order = orderService.placeOrder("  user@test.com  ", List.of(new OrderService.OrderLineRequest(1L, 1)));
        assertThat(order.getCustomerEmail()).isEqualTo("user@test.com");
    }

    @Test
    void placeOrder_blankEmail_throws() {
        assertThatThrownBy(() -> orderService.placeOrder(" ", List.of(new OrderService.OrderLineRequest(1L, 1))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void placeOrder_nullEmail_throws() {
        assertThatThrownBy(() -> orderService.placeOrder(null, List.of(new OrderService.OrderLineRequest(1L, 1))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void placeOrder_emptyItems_throws() {
        assertThatThrownBy(() -> orderService.placeOrder("a@b.com", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void placeOrder_zeroQuantity_throws() {
        assertThatThrownBy(() -> orderService.placeOrder("a@b.com", List.of(new OrderService.OrderLineRequest(1L, 0))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void placeOrder_unknownProduct_throws() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> orderService.placeOrder("a@b.com", List.of(new OrderService.OrderLineRequest(99L, 1))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void placeOrder_insufficientStock_throws() {
        Product p = new Product("SKU-1", "Mouse", new BigDecimal("25.00"), 1, "tech");
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        assertThatThrownBy(() -> orderService.placeOrder("a@b.com", List.of(new OrderService.OrderLineRequest(1L, 2))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cancelOrder_restoresStockAndMarksCancelled() {
        Product p = new Product("SKU-1", "Mouse", new BigDecimal("25.00"), 3, "tech");
        Order order = new Order();
        OrderItem item = new OrderItem();
        item.setOrder(order);
        item.setProductId(1L);
        item.setSku("SKU-1");
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("25.00"));
        order.getItems().add(item);

        when(orderRepository.findById(10L)).thenReturn(Optional.of(order));
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Order cancelled = orderService.cancelOrder(10L);
        assertThat(cancelled.getStatus()).isEqualTo(Order.Status.CANCELLED);
        assertThat(p.getStockQuantity()).isEqualTo(5);
    }

    @Test
    void cancelOrder_alreadyCancelled_throws() {
        Order order = new Order();
        order.setStatus(Order.Status.CANCELLED);
        when(orderRepository.findById(10L)).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> orderService.cancelOrder(10L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void getById_missing_throws() {
        when(orderRepository.findById(77L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> orderService.getById(77L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findByCustomer_delegatesToRepository() {
        when(orderRepository.findByCustomerEmailIgnoreCase("a@b.com")).thenReturn(List.of(new Order()));
        assertThat(orderService.findByCustomer("a@b.com")).hasSize(1);
    }
}
