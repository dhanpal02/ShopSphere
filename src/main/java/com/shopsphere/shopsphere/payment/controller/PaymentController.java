package com.shopsphere.shopsphere.payment.controller;

import com.shopsphere.shopsphere.payment.dto.PaymentResponse;
import com.shopsphere.shopsphere.payment.service.PaymentService;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/orders/{orderId}")
    public PaymentResponse createPayment(
            @PathVariable Long orderId) {

        return paymentService.createPayment(orderId);
    }

    @PostMapping("/{paymentId}/simulate")
    public PaymentResponse simulatePayment(
            @PathVariable Long paymentId,
            @RequestParam boolean success) {

        return paymentService.simulatePayment(paymentId, success);
    }
}