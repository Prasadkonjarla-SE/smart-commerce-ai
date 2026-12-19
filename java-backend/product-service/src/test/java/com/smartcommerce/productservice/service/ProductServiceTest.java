package com.smartcommerce.productservice.service;

import com.smartcommerce.productservice.entity.Product;
import com.smartcommerce.productservice.messaging.CorrelatedKafkaPublisher;
import com.smartcommerce.productservice.messaging.ProductEvent;
import com.smartcommerce.productservice.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    ProductRepository repository;
    @Mock
    CorrelatedKafkaPublisher publisher;

    ProductService service;

    @BeforeEach
    void setUp() {
        // Nothing listens on port 1, so the legacy AI indexing call fails fast and is ignored.
        service = new ProductService(repository, "http://127.0.0.1:1", publisher);
    }

    @Test
    void createPublishesProductCreatedKeyedByProductId() {
        Product saved = product(UUID.randomUUID(), 5);
        when(repository.save(any(Product.class))).thenReturn(saved);

        service.createProduct(new Product());

        ProductEvent event = capturePublished(saved.getId());
        assertThat(event.eventType()).isEqualTo(ProductEvent.PRODUCT_CREATED);
        assertThat(event.productId()).isEqualTo(saved.getId());
    }

    @Test
    void stockUpdatePublishesStockUpdatedWithNewLevel() {
        Product existing = product(UUID.randomUUID(), 5);
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        Optional<Product> result = service.updateStock(existing.getId(), 42);

        assertThat(result).isPresent();
        ProductEvent event = capturePublished(existing.getId());
        assertThat(event.eventType()).isEqualTo(ProductEvent.STOCK_UPDATED);
        assertThat(event.stockQuantity()).isEqualTo(42);
    }

    @Test
    void stockUpdateOfUnknownProductPublishesNothing() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThat(service.updateStock(id, 3)).isEmpty();
        verify(publisher, never()).publish(anyString(), anyString(), any());
    }

    private ProductEvent capturePublished(UUID productId) {
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publish(eq(ProductEvent.TOPIC), eq(productId.toString()), payload.capture());
        return (ProductEvent) payload.getValue();
    }

    private static Product product(UUID id, int stock) {
        Product p = new Product();
        p.setId(id);
        p.setName("Kettle");
        p.setDescription("Electric kettle");
        p.setCategory("home-kitchen");
        p.setPrice(new BigDecimal("999.00"));
        p.setStockQuantity(stock);
        return p;
    }
}
