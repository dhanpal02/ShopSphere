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
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.show-sql=false",
                "jwt.secret=VGhpc0lzQVRlc3RTZWNyZXRLZXlGb3JTaG9wU3BoZXJl",
                "jwt.expiration=60000"
        })
@Import(OrderServiceConcurrencyTest.TestCacheConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OrderServiceConcurrencyTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Test
    void onlyOneOfTwoConcurrentBuyersCanPurchaseTheLastItem() throws Exception {
        User firstBuyer = createUser("first-buyer@example.test");
        User secondBuyer = createUser("second-buyer@example.test");

        Product product = new Product();
        product.setName("Last item");
        product.setDescription("Only one unit in stock");
        product.setPrice(new BigDecimal("19.99"));
        product.setStock(1);
        product.setCategory("Test");
        product = productRepository.saveAndFlush(product);

        CreateOrderRequest request = createOrderRequest(product.getId());
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> firstPurchase = executor.submit(() ->
                    attemptPurchase(firstBuyer, request, ready, start));
            Future<Boolean> secondPurchase = executor.submit(() ->
                    attemptPurchase(secondBuyer, request, ready, start));

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Both buyers should be ready to submit their orders");
            start.countDown();

            int successfulPurchases = countSuccessfulPurchases(
                    firstPurchase.get(20, TimeUnit.SECONDS),
                    secondPurchase.get(20, TimeUnit.SECONDS)
            );

            assertEquals(1, successfulPurchases,
                    "Exactly one buyer should purchase the last item");
        } finally {
            executor.shutdownNow();
        }

        assertEquals(0, productRepository.findById(product.getId())
                        .orElseThrow().getStock(),
                "Stock must never drop below zero");
        assertEquals(1, orderRepository.count(),
                "Only the successful buyer should have an order");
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

    private int countSuccessfulPurchases(boolean first, boolean second) {
        return (first ? 1 : 0) + (second ? 1 : 0);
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
