package com.shopsphere.shopsphere.order.repository;

import com.shopsphere.shopsphere.order.entity.Order;
import com.shopsphere.shopsphere.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByUserOrderByCreatedAtDesc(User user);

    Optional<Order> findByIdAndUser(Long id, User user);
}