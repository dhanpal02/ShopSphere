package com.shopsphere.shopsphere.product.repository;

import com.shopsphere.shopsphere.product.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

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

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shopsphere-product-concurrency;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=30000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.hikari.maximum-pool-size=40",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ProductRepositoryConcurrencyTest {

    private static final int BUYER_COUNT = 30;
    private static final int AVAILABLE_STOCK = 5;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void conditionalStockUpdateAllowsOnlyFiveOfThirtyReservations()
            throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(
                transactionManager);
        transaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        Product product = new Product();
        product.setName("Five unit product");
        product.setDescription("Concurrency test product");
        product.setPrice(new BigDecimal("10.00"));
        product.setStock(AVAILABLE_STOCK);
        product.setCategory("Test");
        Long productId = transaction.execute(status ->
                productRepository.saveAndFlush(product).getId());

        CountDownLatch ready = new CountDownLatch(BUYER_COUNT);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(BUYER_COUNT);

        try {
            List<Future<Integer>> reservations = new ArrayList<>(BUYER_COUNT);
            for (int buyer = 0; buyer < BUYER_COUNT; buyer++) {
                reservations.add(executor.submit(() ->
                        reserveOneUnit(transaction, productId, ready, start)));
            }

            assertTrue(ready.await(20, TimeUnit.SECONDS),
                    "All reservation attempts should be ready");
            start.countDown();

            int successfulReservations = 0;
            int rejectedReservations = 0;
            for (Future<Integer> reservation : reservations) {
                int updatedRows = reservation.get(40, TimeUnit.SECONDS);
                if (updatedRows == 1) {
                    successfulReservations++;
                } else if (updatedRows == 0) {
                    rejectedReservations++;
                }
            }

            assertEquals(AVAILABLE_STOCK, successfulReservations,
                    "Exactly five updates should reserve stock");
            assertEquals(BUYER_COUNT - AVAILABLE_STOCK, rejectedReservations,
                    "The other twenty-five reservations should be rejected");
        } finally {
            start.countDown();
            executor.shutdownNow();
        }

        Integer remainingStock = transaction.execute(status ->
                productRepository.findById(productId)
                        .orElseThrow()
                        .getStock());
        assertEquals(0, remainingStock,
                "The stock update must not make inventory negative");
    }

    private int reserveOneUnit(
            TransactionTemplate transaction,
            Long productId,
            CountDownLatch ready,
            CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException(
                    "Timed out waiting to start reservation");
        }

        Integer updatedRows = transaction.execute(status ->
                productRepository.decreaseStockIfAvailable(productId, 1));
        return updatedRows == null ? 0 : updatedRows;
    }
}
