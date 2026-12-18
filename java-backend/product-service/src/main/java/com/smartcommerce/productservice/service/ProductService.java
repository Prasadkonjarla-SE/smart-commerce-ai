package com.smartcommerce.productservice.service;

import com.smartcommerce.productservice.dto.*;
import com.smartcommerce.productservice.entity.Product;
import com.smartcommerce.productservice.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

@Service
public class ProductService {
    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    private final ProductRepository productRepository;
    private final RestClient restClient;

    public ProductService(ProductRepository productRepository, @Value("${ai.service.url}") String aiServiceUrl) {
        this.productRepository = productRepository;
        this.restClient = RestClient.builder().baseUrl(aiServiceUrl).build();
    }

    public Product createProduct(Product product) {
        Product saved = productRepository.save(product);
        try {
            restClient.post()
                    .uri("/ai/embed-product")
                    .body(new AiEmbedRequest(saved.getId(), saved.getName(), saved.getDescription(), saved.getCategory(), saved.getPrice()))
                    .retrieve()
                    .toBodilessEntity();
            log.info("Indexed product {} in Python AI service", saved.getId());
        } catch (Exception e) {
            log.warn("Python AI service unavailable during indexing (will sync later): {}", e.getMessage());
        }
        return saved;
    }

    public List<Product> getAllProducts() {
        return productRepository.findAll();
    }

    public List<Product> smartSearch(String query) {
        try {
            AiSearchResponse response = restClient.post()
                    .uri("/ai/search")
                    .body(new AiSearchRequest(query, 5))
                    .retrieve()
                    .body(AiSearchResponse.class);

            if (response != null && response.matches() != null && !response.matches().isEmpty()) {
                List<UUID> ids = response.matches().stream().map(AiSearchMatch::productId).toList();
                return productRepository.findAllById(ids);
            }
        } catch (Exception e) {
            log.warn("AI search failed, falling back to SQL keyword search: {}", e.getMessage());
        }
        return productRepository.findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase(query, query);
    }
}
