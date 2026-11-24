package com.shopsphere.shopsphere.product.repository;

import com.shopsphere.shopsphere.product.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
class ProductRepositoryConcurrencyTest {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void conditionalStockUpdateAllowsOnlyOneConcurrentReservation()
            throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(
                transactionManager);
        transaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        Product product = new Product();
        product.setName("One unit product");
        product.setDescription("Concurrency test product");
        product.setPrice(new BigDecimal("10.00"));
        product.setStock(1);
        product.setCategory("Test");
        Long productId = transaction.execute(status ->
                productRepository.saveAndFlush(product).getId());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Integer> firstReservation = executor.submit(() ->
                    reserveOneUnit(transaction, productId, ready, start));
            Future<Integer> secondReservation = executor.submit(()
                    -> reserveOneUnit(transaction, productId, ready, start));

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Both reservation attempts should be ready");
            start.countDown();

            int firstResult = firstReservation.get(20, TimeUnit.SECONDS);
            int secondResult = secondReservation.get(20, TimeUnit.SECONDS);

            assertTrue(
                    (firstResult == 1 && secondResult == 0)
                            || (firstResult == 0 && secondResult == 1),
                    "Exactly one update should reserve the last unit");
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
