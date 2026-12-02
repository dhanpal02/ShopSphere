package com.shopsphere.shopsphere.order.service;

import com.shopsphere.shopsphere.common.exception.InvalidOrderStateException;
import com.shopsphere.shopsphere.order.entity.Order;
import com.shopsphere.shopsphere.order.entity.OrderItem;
import com.shopsphere.shopsphere.order.entity.OrderStatus;
import com.shopsphere.shopsphere.order.repository.OrderRepository;
import com.shopsphere.shopsphere.payment.entity.PaymentStatus;
import com.shopsphere.shopsphere.payment.repository.PaymentRepository;
import com.shopsphere.shopsphere.payment.service.PaymentService;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shopsphere-order-cancellation;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=30000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.hikari.maximum-pool-size=10",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=VGhpc0lzQVRlc3RTZWNyZXRLZXlGb3JTaG9wU3BoZXJl",
        "jwt.expiration=60000"
})
@Import(OrderCancellationConcurrencyTest.TestCacheConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OrderCancellationConcurrencyTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Test
    void simultaneousCancellationRestoresStockOnlyOnce() throws Exception {
        TestOrder fixture = createPlacedOrder(4);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<ActionResult> first = executor.submit(() -> cancel(
                    fixture.user(), fixture.orderId(), ready, start));
            Future<ActionResult> second = executor.submit(() -> cancel(
                    fixture.user(), fixture.orderId(), ready, start));

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Both cancellation requests should be ready");
            start.countDown();

            List<ActionResult> results = List.of(
                    first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS));
            assertEquals(1, count(results, ActionResult.SUCCEEDED),
                    "Exactly one cancellation should succeed");
            assertEquals(1, count(results, ActionResult.REJECTED),
                    "The duplicate cancellation should see the updated state");
        } finally {
            start.countDown();
            executor.shutdownNow();
        }

        assertEquals(5, productRepository.findById(fixture.productId())
                        .orElseThrow().getStock(),
                "Cancelling one reserved unit should restore exactly one unit");
        assertEquals(OrderStatus.CANCELLED,
                orderRepository.findById(fixture.orderId())
                        .orElseThrow().getStatus());
        assertFalse(paymentRepository.findByOrder_Id(fixture.orderId()).isPresent(),
                "Cancellation must not create a payment");
    }

    @Test
    void cancellationAndPaymentInitiationCannotBothWin() throws Exception {
        TestOrder fixture = createPlacedOrder(4);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<ActionResult> cancellation = executor.submit(() -> cancel(
                    fixture.user(), fixture.orderId(), ready, start));
            Future<ActionResult> payment = executor.submit(() -> initiatePayment(
                    fixture.user(), fixture.orderId(), ready, start));

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Cancellation and payment should both be ready");
            start.countDown();

            List<ActionResult> results = List.of(
                    cancellation.get(30, TimeUnit.SECONDS),
                    payment.get(30, TimeUnit.SECONDS));
            assertEquals(1, count(results, ActionResult.SUCCEEDED),
                    "Exactly one competing state transition should succeed");
            assertEquals(1, count(results, ActionResult.REJECTED),
                    "The losing operation should be rejected after locking");
        } finally {
            start.countDown();
            executor.shutdownNow();
        }

        Order finalOrder = orderRepository.findById(fixture.orderId())
                .orElseThrow();
        Product finalProduct = productRepository.findById(fixture.productId())
                .orElseThrow();

        if (finalOrder.getStatus() == OrderStatus.CANCELLED) {
            assertEquals(5, finalProduct.getStock(),
                    "Cancellation winning the row lock restores stock once");
            assertFalse(paymentRepository.findByOrder_Id(fixture.orderId()).isPresent(),
                    "A cancelled order must not have a payment");
        } else {
            assertEquals(OrderStatus.PAYMENT_PENDING, finalOrder.getStatus(),
                    "If payment wins, the order must await payment");
            assertEquals(4, finalProduct.getStock(),
                    "Payment initiation must keep the reserved unit deducted");
            var payment = paymentRepository.findByOrder_Id(fixture.orderId())
                    .orElseThrow();
            assertEquals(PaymentStatus.PENDING, payment.getStatus());
        }
    }

    private TestOrder createPlacedOrder(int remainingStock) {
        String suffix = UUID.randomUUID().toString();

        User user = new User();
        user.setName("Concurrency buyer");
        user.setEmail("buyer-" + suffix + "@example.test");
        user.setPassword("not-used-by-this-test");
        user = userRepository.saveAndFlush(user);

        Product product = new Product();
        product.setName("Reserved item " + suffix);
        product.setDescription("One unit already reserved by the order");
        product.setPrice(new BigDecimal("25.00"));
        product.setStock(remainingStock);
        product.setCategory("Test");
        product = productRepository.saveAndFlush(product);

        LocalDateTime now = LocalDateTime.now();
        Order order = new Order();
        order.setUser(user);
        order.setTotalAmount(new BigDecimal("25.00"));
        order.setStatus(OrderStatus.PLACED);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);

        OrderItem item = new OrderItem();
        item.setOrder(order);
        item.setProduct(product);
        item.setQuantity(1);
        item.setPrice(new BigDecimal("25.00"));
        order.setItems(new ArrayList<>(List.of(item)));

        order = orderRepository.saveAndFlush(order);
        return new TestOrder(user, product.getId(), order.getId());
    }

    private ActionResult cancel(
            User user,
            Long orderId,
            CountDownLatch ready,
            CountDownLatch start) throws InterruptedException {
        installUserContext(user);
        try {
            ready.countDown();
            awaitStart(start);
            orderService.cancelOrder(orderId);
            return ActionResult.SUCCEEDED;
        } catch (InvalidOrderStateException exception) {
            return ActionResult.REJECTED;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private ActionResult initiatePayment(
            User user,
            Long orderId,
            CountDownLatch ready,
            CountDownLatch start) throws InterruptedException {
        installUserContext(user);
        try {
            ready.countDown();
            awaitStart(start);
            paymentService.createPayment(orderId);
            return ActionResult.SUCCEEDED;
        } catch (ResponseStatusException exception) {
            assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
            return ActionResult.REJECTED;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void installUserContext(User user) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                user,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        SecurityContextHolder.setContext(context);
    }

    private void awaitStart(CountDownLatch start) throws InterruptedException {
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Timed out waiting to start operation");
        }
    }

    private long count(List<ActionResult> results, ActionResult expected) {
        return results.stream().filter(result -> result == expected).count();
    }

    private enum ActionResult {
        SUCCEEDED,
        REJECTED
    }

    private record TestOrder(User user, Long productId, Long orderId) { }

    @TestConfiguration
    static class TestCacheConfiguration {

        @Bean
        @Primary
        CacheManager testCacheManager() {
            return new ConcurrentMapCacheManager("products");
        }
    }
}
