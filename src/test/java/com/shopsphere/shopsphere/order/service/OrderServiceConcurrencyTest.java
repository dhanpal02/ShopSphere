package com.shopsphere.shopsphere.order.service;

import com.shopsphere.shopsphere.common.exception.InsufficientStockException;
import com.shopsphere.shopsphere.order.dto.CreateOrderItemRequest;
import com.shopsphere.shopsphere.order.dto.CreateOrderRequest;
import com.shopsphere.shopsphere.order.repository.OrderRepository;
import com.shopsphere.shopsphere.product.entity.Product;
import com.shopsphere.shopsphere.product.repository.ProductRepository;
import com.shopsphere.shopsphere.user.entity.User;
import com.shopsphere.shopsphere.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
                "spring.datasource.url=jdbc:h2:mem:shopsphere-concurrency;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.datasource.hikari.maximum-pool-size=40",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.show-sql=false",
                "jwt.secret=VGhpc0lzQVRlc3RTZWNyZXRLZXlGb3JTaG9wU3BoZXJl",
                "jwt.expiration=60000"
        })
@Import(OrderServiceConcurrencyTest.TestCacheConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OrderServiceConcurrencyTest {

    private static final int BUYER_COUNT = 30;
    private static final int AVAILABLE_STOCK = 5;

    @Autowired
    private OrderService orderService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Test
    void onlyFiveOfThirtyConcurrentBuyersCanPurchaseFiveItems()
            throws Exception {
        Product product = new Product();
        product.setName("Limited stock item");
        product.setDescription("Only five units in stock");
        product.setPrice(new BigDecimal("19.99"));
        product.setStock(AVAILABLE_STOCK);
        product.setCategory("Test");
        product = productRepository.saveAndFlush(product);

        CreateOrderRequest request = createOrderRequest(product.getId());
        CountDownLatch ready = new CountDownLatch(BUYER_COUNT);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(BUYER_COUNT);
        try {
            List<Future<Boolean>> purchases = new ArrayList<>(BUYER_COUNT);
            for (int buyerNumber = 1; buyerNumber <= BUYER_COUNT; buyerNumber++) {
                User buyer = createUser(
                        "buyer-%02d@example.test".formatted(buyerNumber));
                purchases.add(executor.submit(() ->
                        attemptPurchase(buyer, request, ready, start)));
            }

            assertTrue(ready.await(20, TimeUnit.SECONDS),
                    "All buyers should be ready to submit their orders");
            start.countDown();

            int successfulPurchases = 0;
            for (Future<Boolean> purchase : purchases) {
                if (purchase.get(30, TimeUnit.SECONDS)) {
                    successfulPurchases++;
                }
            }

            assertEquals(AVAILABLE_STOCK, successfulPurchases,
                    "Exactly five buyers should purchase the available items");
        } finally {
            start.countDown();
            executor.shutdownNow();
        }

        assertEquals(0, productRepository.findById(product.getId())
                        .orElseThrow().getStock(),
                "Stock must never drop below zero");
        assertEquals(AVAILABLE_STOCK, orderRepository.count(),
                "Only the five successful buyers should have orders");
    }

    private User createUser(String email) {
        User user = new User();
        user.setName(email);
        user.setEmail(email);
        user.setPassword("not-used-by-this-test");
        return userRepository.saveAndFlush(user);
    }

    private CreateOrderRequest createOrderRequest(Long productId) {
        CreateOrderItemRequest item = new CreateOrderItemRequest();
        item.setProductId(productId);
        item.setQuantity(1);

        CreateOrderRequest request = new CreateOrderRequest();
        request.setItems(List.of(item));
        return request;
    }

    private boolean attemptPurchase(
            User buyer,
            CreateOrderRequest request,
            CountDownLatch ready,
            CountDownLatch start) throws InterruptedException {

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                buyer,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        ));
        SecurityContextHolder.setContext(context);

        try {
            ready.countDown();
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to start purchase");
            }

            orderService.createOrder(request);
            return true;
        } catch (InsufficientStockException exception) {
            return false;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @TestConfiguration
    static class TestCacheConfiguration {

        @Bean
        @Primary
        CacheManager testCacheManager() {
            return new ConcurrentMapCacheManager("products");
        }
    }
}
