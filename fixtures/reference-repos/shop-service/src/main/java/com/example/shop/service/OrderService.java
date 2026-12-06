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
