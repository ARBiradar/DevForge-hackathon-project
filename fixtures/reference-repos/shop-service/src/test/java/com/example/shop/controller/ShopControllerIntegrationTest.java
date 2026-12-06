package com.example.shop.controller;

import com.example.shop.repository.OrderRepository;
import com.example.shop.repository.ProductRepository;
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
class ShopControllerIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;
    @Autowired private OrderRepository orderRepository;

    @BeforeEach
    void clean() {
        orderRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    void createAndListProduct_succeeds() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"LAP-1\",\"name\":\"Laptop\",\"price\":1000.00,\"stockQuantity\":4,\"category\":\"electronics\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("LAP-1"));

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void createProduct_invalidPrice_returns400() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"BAD-1\",\"name\":\"Bad\",\"price\":0,\"stockQuantity\":4}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createProduct_duplicateSku_returns409() throws Exception {
        String payload = "{\"sku\":\"DUP-1\",\"name\":\"Item\",\"price\":10.00,\"stockQuantity\":2,\"category\":\"misc\"}";
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isCreated());
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isConflict());
    }

    @Test
    void getProduct_notFound_returns404() throws Exception {
        mockMvc.perform(get("/api/products/9999")).andExpect(status().isNotFound());
    }

    @Test
    void filterProductsByCategory_returnsMatchingOnly() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"A1\",\"name\":\"A\",\"price\":10.00,\"stockQuantity\":5,\"category\":\"books\"}")).andExpect(status().isCreated());
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"B1\",\"name\":\"B\",\"price\":20.00,\"stockQuantity\":5,\"category\":\"games\"}")).andExpect(status().isCreated());

        mockMvc.perform(get("/api/products?category=books"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].sku").value("A1"));
    }

    @Test
    void adjustStock_missingDelta_returns400() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"S1\",\"name\":\"S\",\"price\":10.00,\"stockQuantity\":5,\"category\":\"books\"}")).andExpect(status().isCreated());
        Long id = productRepository.findBySku("S1").orElseThrow().getId();
        mockMvc.perform(patch("/api/products/" + id + "/stock").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void placeAndGetOrder_succeedsAndDecrementsStock() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"ORD-1\",\"name\":\"Desk\",\"price\":50.00,\"stockQuantity\":5,\"category\":\"home\"}")).andExpect(status().isCreated());
        Long id = productRepository.findBySku("ORD-1").orElseThrow().getId();

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerEmail\":\"buyer@example.com\",\"items\":[{\"productId\":" + id + ",\"quantity\":2}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subtotal").value(100.00))
                .andExpect(jsonPath("$.taxAmount").value(8.00))
                .andExpect(jsonPath("$.totalAmount").value(108.00));

        mockMvc.perform(get("/api/products/" + id)).andExpect(jsonPath("$.stockQuantity").value(3));
    }

    @Test
    void placeOrder_insufficientStock_returns409() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"LOW-1\",\"name\":\"Chair\",\"price\":50.00,\"stockQuantity\":1,\"category\":\"home\"}")).andExpect(status().isCreated());
        Long id = productRepository.findBySku("LOW-1").orElseThrow().getId();

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerEmail\":\"buyer@example.com\",\"items\":[{\"productId\":" + id + ",\"quantity\":2}]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void cancelOrder_restoresStock() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"CAN-1\",\"name\":\"Lamp\",\"price\":30.00,\"stockQuantity\":5,\"category\":\"home\"}")).andExpect(status().isCreated());
        Long prodId = productRepository.findBySku("CAN-1").orElseThrow().getId();

        String orderJson = mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerEmail\":\"c@example.com\",\"items\":[{\"productId\":" + prodId + ",\"quantity\":3}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String orderId = orderJson.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(post("/api/orders/" + orderId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/products/" + prodId)).andExpect(jsonPath("$.stockQuantity").value(5));
    }

    @Test
    void listOrdersByCustomer_returnsOrders() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"L1\",\"name\":\"Mat\",\"price\":20.00,\"stockQuantity\":5,\"category\":\"home\"}")).andExpect(status().isCreated());
        Long prodId = productRepository.findBySku("L1").orElseThrow().getId();

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"cust@example.com\",\"items\":[{\"productId\":" + prodId + ",\"quantity\":1}]}")).andExpect(status().isCreated());

        mockMvc.perform(get("/api/orders?customerEmail=cust@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }
}
