package com.shopsphere.shopsphere.order.service;

import com.shopsphere.shopsphere.common.exception.InsufficientStockException;
import com.shopsphere.shopsphere.common.exception.InvalidOrderStateException;
import com.shopsphere.shopsphere.common.exception.OrderNotFoundException;
import com.shopsphere.shopsphere.common.exception.ProductNotFoundException;
import com.shopsphere.shopsphere.order.dto.CreateOrderItemRequest;
import com.shopsphere.shopsphere.order.dto.CreateOrderRequest;
import com.shopsphere.shopsphere.order.dto.OrderItemResponse;
import com.shopsphere.shopsphere.order.dto.OrderResponse;
import com.shopsphere.shopsphere.order.entity.Order;
import com.shopsphere.shopsphere.order.entity.OrderItem;
import com.shopsphere.shopsphere.order.entity.OrderStatus;
import com.shopsphere.shopsphere.order.repository.OrderRepository;
import com.shopsphere.shopsphere.product.entity.Product;
import com.shopsphere.shopsphere.product.repository.ProductRepository;
import com.shopsphere.shopsphere.user.entity.User;
import com.shopsphere.shopsphere.user.repository.UserRepository;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CacheManager cacheManager;

    public OrderService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            CacheManager cacheManager) {

        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.cacheManager = cacheManager;
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {

        User user = (User) SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getPrincipal();

        Order order = new Order();

        order.setUser(user);
        order.setStatus(OrderStatus.PLACED);
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());

        BigDecimal totalAmount = BigDecimal.ZERO;

        List<OrderItem> orderItems = new ArrayList<>();

        for (CreateOrderItemRequest itemRequest : request.getItems()) {

            Product product = productRepository
                    .findById(itemRequest.getProductId())
                    .orElseThrow(() ->
                            new ProductNotFoundException(
                                    "Product not found: "
                                            + itemRequest.getProductId()
                            ));

            int requestedQuantity = itemRequest.getQuantity();

            int updatedRows = productRepository.decreaseStockIfAvailable(
                    product.getId(),
                    requestedQuantity
            );

            if (updatedRows == 0) {
                throw new InsufficientStockException(
                        "Insufficient stock for product: "
                                + product.getName()
                );
            }

            BigDecimal itemTotal = product.getPrice()
                    .multiply(BigDecimal.valueOf(requestedQuantity));

            totalAmount = totalAmount.add(itemTotal);

            OrderItem orderItem = new OrderItem();

            orderItem.setOrder(order);
            orderItem.setProduct(product);
            orderItem.setQuantity(requestedQuantity);

            // Preserve the product price at the time of purchase.
            orderItem.setPrice(product.getPrice());

            orderItems.add(orderItem);
        }

        order.setTotalAmount(totalAmount);
        order.setItems(orderItems);

        Order savedOrder = orderRepository.save(order);

        evictProductCacheAfterCommit();

        return mapToResponse(savedOrder);
    }

    private OrderResponse mapToResponse(Order order) {

        List<OrderItemResponse> items = order.getItems()
                .stream()
                .map(item -> new OrderItemResponse(
                        item.getProduct().getId(),
                        item.getProduct().getName(),
                        item.getQuantity(),
                        item.getPrice()
                ))
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getTotalAmount(),
                order.getStatus(),
                order.getCreatedAt(),
                items
        );
    }

    public List<OrderResponse> getMyOrders() {

        User user = (User) SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getPrincipal();

        List<Order> orders =
                orderRepository.findByUserOrderByCreatedAtDesc(user);

        return orders.stream()
                .map(this::mapToResponse)
                .toList();
    }

    public OrderResponse getOrderById(Long id) {

        User user = (User) SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getPrincipal();

        Order order = orderRepository
                .findByIdAndUser(id, user)
                .orElseThrow(() ->
                        new OrderNotFoundException("Order not found"));

        return mapToResponse(order);
    }

    @Transactional
    public OrderResponse cancelOrder(Long orderId) {

        User user = (User) SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getPrincipal();

        Order order = orderRepository
                .findByIdAndUserForUpdate(orderId, user)
                .orElseThrow(() ->
                        new OrderNotFoundException("Order not found"));

        if (order.getStatus() != OrderStatus.PLACED) {
            throw new InvalidOrderStateException(
                    "Only placed orders can be cancelled");
        }

        LocalDateTime now = LocalDateTime.now();

        for (OrderItem item : order.getItems()) {

                int updatedRows = productRepository.increaseStock(
                        item.getProduct().getId(),
                        item.getQuantity(),
                        now);

                if (updatedRows == 0) {
                        throw new RuntimeException(
                                "Could not restore stock for product: "
                                        + item.getProduct().getId());
                }
        }

        order.setStatus(OrderStatus.CANCELLED);
        order.setUpdatedAt(now);

        Order cancelledOrder = orderRepository.save(order);

        evictProductCacheAfterCommit();

        return mapToResponse(cancelledOrder);
    }

    private void evictProductCacheAfterCommit() {

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            evictProductCache();
                        }
                    });
        } else {
            evictProductCache();
        }
    }

    private void evictProductCache() {

        Cache cache = cacheManager.getCache("products");

        if (cache != null) {
            cache.clear();
        }
    }
}
