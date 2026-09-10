package com.shopsphere.shopsphere.product.service;

import com.shopsphere.shopsphere.common.exception.ProductAlreadyExistsException;
import com.shopsphere.shopsphere.product.dto.CreateProductRequest;
import com.shopsphere.shopsphere.product.entity.Product;
import com.shopsphere.shopsphere.product.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void shouldCreateProductSuccessfully() {

        CreateProductRequest request = new CreateProductRequest();

        request.setName("iPhone 16");
        request.setDescription("Apple flagship phone");
        request.setPrice(new BigDecimal("89999"));
        request.setStock(10);
        request.setCategory("Mobiles");
        request.setImageUrl("iphone16.jpg");

        when(productRepository.existsByName("iPhone 16"))
                .thenReturn(false);

        Product savedProduct = new Product();

        savedProduct.setId(1L);
        savedProduct.setName("iPhone 16");
        savedProduct.setDescription("Apple flagship phone");
        savedProduct.setPrice(new BigDecimal("89999"));
        savedProduct.setStock(10);
        savedProduct.setCategory("Mobiles");
        savedProduct.setImageUrl("iphone16.jpg");

        when(productRepository.save(any(Product.class)))
                .thenReturn(savedProduct);

        var response = productService.createProduct(request);

        assertNotNull(response);
        assertEquals(1L, response.getId());
        assertEquals("iPhone 16", response.getName());
        assertEquals(new BigDecimal("89999"), response.getPrice());

        verify(productRepository)
                .existsByName("iPhone 16");

        verify(productRepository)
                .save(any(Product.class));
    }

    @Test
    void shouldThrowExceptionWhenProductAlreadyExists() {

        CreateProductRequest request = new CreateProductRequest();

        request.setName("iPhone 16");
        request.setDescription("Apple flagship phone");
        request.setPrice(new BigDecimal("89999"));
        request.setStock(10);
        request.setCategory("Mobiles");
        request.setImageUrl("iphone16.jpg");

        when(productRepository.existsByName("iPhone 16"))
                .thenReturn(true);

        assertThrows(
                ProductAlreadyExistsException.class,
                () -> productService.createProduct(request)
        );

        verify(productRepository)
                .existsByName("iPhone 16");

        verify(productRepository, never())
                .save(any(Product.class));
    }

}