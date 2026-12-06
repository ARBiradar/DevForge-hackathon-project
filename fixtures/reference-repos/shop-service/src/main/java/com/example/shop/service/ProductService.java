package com.example.shop.service;

import com.example.shop.entity.Product;
import com.example.shop.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
