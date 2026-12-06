package com.example.shop.service;

import com.example.shop.entity.Product;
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
class ProductServiceTest {
    @Mock private ProductRepository productRepository;
    private ProductService productService;

    @BeforeEach
    void setUp() {
        productService = new ProductService(productRepository);
    }

    @Test
    void findAll_withoutCategory_returnsAll() {
        when(productRepository.findAll()).thenReturn(List.of(new Product("SKU-1", "Book", new BigDecimal("10.00"), 5, "books")));
        assertThat(productService.findAll(null)).hasSize(1);
    }

    @Test
    void findAll_blankCategory_returnsAll() {
        when(productRepository.findAll()).thenReturn(List.of());
        assertThat(productService.findAll("   ")).isEmpty();
        verify(productRepository).findAll();
    }

    @Test
    void findAll_withCategory_filtersTrimmed() {
        when(productRepository.findByCategoryIgnoreCase("books")).thenReturn(List.of(new Product("SKU-1", "Book", new BigDecimal("10.00"), 5, "books")));
        assertThat(productService.findAll(" books ")).hasSize(1);
    }

    @Test
    void getById_existing_returnsProduct() {
        Product p = new Product("SKU-1", "Book", new BigDecimal("10.00"), 5, "books");
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        assertThat(productService.getById(1L).getSku()).isEqualTo("SKU-1");
    }

    @Test
    void getById_missing_throws() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> productService.getById(99L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_uniqueSku_saves() {
        Product p = new Product("SKU-2", "Pen", new BigDecimal("2.50"), 10, "office");
        when(productRepository.findBySku("SKU-2")).thenReturn(Optional.empty());
        when(productRepository.save(p)).thenReturn(p);
        assertThat(productService.create(p).getSku()).isEqualTo("SKU-2");
    }

    @Test
    void create_duplicateSku_throws() {
        Product p = new Product("SKU-2", "Pen", new BigDecimal("2.50"), 10, "office");
        when(productRepository.findBySku("SKU-2")).thenReturn(Optional.of(p));
        assertThatThrownBy(() -> productService.create(p)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void adjustStock_positiveDelta_increasesStock() {
        Product p = new Product("SKU-1", "Book", new BigDecimal("10.00"), 5, "books");
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        when(productRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(productService.adjustStock(1L, 3).getStockQuantity()).isEqualTo(8);
    }

    @Test
    void adjustStock_validNegativeDelta_decreasesStock() {
        Product p = new Product("SKU-1", "Book", new BigDecimal("10.00"), 5, "books");
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        when(productRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(productService.adjustStock(1L, -5).getStockQuantity()).isEqualTo(0);
    }

    @Test
    void adjustStock_belowZero_throws() {
        Product p = new Product("SKU-1", "Book", new BigDecimal("10.00"), 2, "books");
        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        assertThatThrownBy(() -> productService.adjustStock(1L, -3)).isInstanceOf(IllegalStateException.class);
    }
}
