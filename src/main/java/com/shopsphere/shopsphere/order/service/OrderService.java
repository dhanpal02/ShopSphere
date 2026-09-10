package com.shopsphere.shopsphere.order.service;

import com.shopsphere.shopsphere.common.exception.ProductNotFoundException;
import com.shopsphere.shopsphere.order.dto.CreateOrderItemRequest;
import com.shopsphere.shopsphere.order.dto.CreateOrderRequest;
import com.shopsphere.shopsphere.order.dto.OrderResponse;
import com.shopsphere.shopsphere.order.entity.Order;
import com.shopsphere.shopsphere.order.entity.OrderItem;
import com.shopsphere.shopsphere.order.entity.OrderStatus;
import com.shopsphere.shopsphere.order.repository.OrderRepository;
import com.shopsphere.shopsphere.product.entity.Product;
import com.shopsphere.shopsphere.product.repository.ProductRepository;
import com.shopsphere.shopsphere.user.entity.User;
import com.shopsphere.shopsphere.user.repository.UserRepository;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.shopsphere.shopsphere.order.dto.OrderItemResponse;
import com.shopsphere.shopsphere.order.dto.OrderResponse;
import org.springframework.cache.CacheManager;

import java.util.List;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;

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

        ArrayList<OrderItem> orderItems = new ArrayList<>();

        for (CreateOrderItemRequest itemRequest : request.getItems()) {

            Product product = productRepository
                    .findById(itemRequest.getProductId())
                    .orElseThrow(() ->
                            new ProductNotFoundException(
                                    "Product not found: "
                                            + itemRequest.getProductId()
                            ));

            int requestedQuantity = itemRequest.getQuantity();

            if (product.getStock() < requestedQuantity) {
                throw new RuntimeException(
                        "Insufficient stock for product: "
                                + product.getName()
                );
            }

            BigDecimal itemTotal =
                    product.getPrice()
                            .multiply(
                                    BigDecimal.valueOf(requestedQuantity)
                            );

            totalAmount = totalAmount.add(itemTotal);

            OrderItem orderItem = new OrderItem();

            orderItem.setOrder(order);
            orderItem.setProduct(product);
            orderItem.setQuantity(requestedQuantity);

            // Store price at the time of purchase
            orderItem.setPrice(product.getPrice());

            orderItems.add(orderItem);

            // Reduce stock
            product.setStock(
                    product.getStock() - requestedQuantity
            );
        }

        order.setTotalAmount(totalAmount);
        order.setItems(orderItems);

        Order savedOrder = orderRepository.save(order);
        evictProductCache();

        return mapToResponse(savedOrder);
    }

    private OrderResponse mapToResponse(Order order) {

        List<OrderItemResponse> items =
                order.getItems()
                        .stream()
                        .map(item ->
                                new OrderItemResponse(
                                        item.getProduct().getId(),
                                        item.getProduct().getName(),
                                        item.getQuantity(),
                                        item.getPrice()
                                )
                        )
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
                                new RuntimeException("Order not found"));

                return mapToResponse(order);
        }

        @Transactional
        public OrderResponse cancelOrder(Long orderId) {

                User user = (User) SecurityContextHolder
                        .getContext()
                        .getAuthentication()
                        .getPrincipal();

                Order order = orderRepository
                        .findByIdAndUser(orderId, user)
                        .orElseThrow(() ->
                                new RuntimeException("Order not found"));

                if (order.getStatus() == OrderStatus.CANCELLED) {
                        throw new RuntimeException("Order is already cancelled");
                }

                for (OrderItem item : order.getItems()) {

                        Product product = item.getProduct();

                        product.setStock(
                                product.getStock() + item.getQuantity()
                        );

                        productRepository.save(product);
                }

                order.setStatus(OrderStatus.CANCELLED);
                order.setUpdatedAt(LocalDateTime.now());

                Order cancelledOrder = orderRepository.save(order);
                evictProductCache();

                return mapToResponse(cancelledOrder);
        }

        private void evictProductCache() {

                var cache = cacheManager.getCache("products");

                if (cache != null) {
                        cache.clear();
                }
                }
}