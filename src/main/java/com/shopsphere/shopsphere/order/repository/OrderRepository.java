package com.shopsphere.shopsphere.order.repository;

import com.shopsphere.shopsphere.order.entity.Order;
import com.shopsphere.shopsphere.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByUserOrderByCreatedAtDesc(User user);

    Optional<Order> findByIdAndUser(Long id, User user);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o FROM Order o
        WHERE o.id = :orderId
        AND o.user = :user
        """)
    Optional<Order> findByIdAndUserForUpdate(
            @Param("orderId") Long orderId,
            @Param("user") User user);
}