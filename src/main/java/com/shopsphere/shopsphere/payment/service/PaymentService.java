package com.shopsphere.shopsphere.payment.service;

import com.shopsphere.shopsphere.order.entity.Order;
import com.shopsphere.shopsphere.order.entity.OrderItem;
import com.shopsphere.shopsphere.order.entity.OrderStatus;
import com.shopsphere.shopsphere.order.repository.OrderRepository;
import com.shopsphere.shopsphere.payment.dto.PaymentResponse;
import com.shopsphere.shopsphere.payment.entity.Payment;
import com.shopsphere.shopsphere.payment.entity.PaymentStatus;
import com.shopsphere.shopsphere.payment.repository.PaymentRepository;
import com.shopsphere.shopsphere.product.repository.ProductRepository;
import com.shopsphere.shopsphere.user.entity.User;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final CacheManager cacheManager;

    public PaymentService(
            PaymentRepository paymentRepository,
            OrderRepository orderRepository,
            ProductRepository productRepository,
            CacheManager cacheManager) {

        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.cacheManager = cacheManager;
    }

    private User getCurrentUser() {
        return (User) SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getPrincipal();
    }

    @Transactional
    public PaymentResponse createPayment(Long orderId) {

        User user = getCurrentUser();

        Order order = orderRepository
                .findByIdAndUserForUpdate(orderId, user)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Order not found"));

        // One payment record per order in this simplified design.
        var existingPayment = paymentRepository.findByOrder_Id(orderId);

        if (existingPayment.isPresent()) {
            return mapToResponse(existingPayment.get());
        }

        if (order.getStatus() != OrderStatus.PLACED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only placed orders can initiate payment");
        }

        LocalDateTime now = LocalDateTime.now();

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency("INR");
        payment.setStatus(PaymentStatus.PENDING);
        payment.setCreatedAt(now);
        payment.setUpdatedAt(now);

        order.setStatus(OrderStatus.PAYMENT_PENDING);
        order.setUpdatedAt(now);

        orderRepository.save(order);

        Payment savedPayment = paymentRepository.save(payment);

        return mapToResponse(savedPayment);
    }

    @Transactional
    public PaymentResponse simulatePayment(
            Long paymentId,
            boolean success) {

        User user = getCurrentUser();

        Payment payment = paymentRepository
                .findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Payment not found"));

        Long orderId = payment.getOrder().getId();

        Order order = orderRepository
                .findByIdAndUserForUpdate(orderId, user)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Payment not found"));

        if (payment.getStatus() != PaymentStatus.PENDING) {
            // Do not process a completed payment twice.
            return mapToResponse(payment);
        }

        if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order is no longer awaiting payment");
        }

        LocalDateTime now = LocalDateTime.now();

        if (success) {

            payment.setStatus(PaymentStatus.SUCCESS);
            order.setStatus(OrderStatus.PAID);

        } else {

            payment.setStatus(PaymentStatus.FAILED);
            order.setStatus(OrderStatus.PAYMENT_FAILED);

            // Order creation reserved the stock.
            // Release that reservation after payment failure.
            for (OrderItem item : order.getItems()) {

                int updatedRows = productRepository.increaseStock(
                        item.getProduct().getId(),
                        item.getQuantity(),
                        now);

                if (updatedRows == 0) {
                    throw new IllegalStateException(
                            "Could not restore stock for product "
                                    + item.getProduct().getId());
                }
            }

            clearProductCacheAfterCommit();
        }

        payment.setUpdatedAt(now);
        order.setUpdatedAt(now);

        orderRepository.save(order);
        Payment savedPayment = paymentRepository.save(payment);

        return mapToResponse(savedPayment);
    }

    private PaymentResponse mapToResponse(Payment payment) {

        return new PaymentResponse(
                payment.getId(),
                payment.getOrder().getId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getCreatedAt(),
                payment.getUpdatedAt());
    }

    private void clearProductCacheAfterCommit() {

        if (TransactionSynchronizationManager.isSynchronizationActive()) {

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {
                            clearProductCache();
                        }
                    });

        } else {
            clearProductCache();
        }
    }

    private void clearProductCache() {

        Cache cache = cacheManager.getCache("products");

        if (cache != null) {
            cache.clear();
        }
    }
}