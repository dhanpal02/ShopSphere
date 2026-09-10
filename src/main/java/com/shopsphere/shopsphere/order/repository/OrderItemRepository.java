package com.shopsphere.shopsphere.order.repository;

import com.shopsphere.shopsphere.order.entity.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
}