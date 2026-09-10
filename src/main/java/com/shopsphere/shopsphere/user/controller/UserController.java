package com.shopsphere.shopsphere.user.controller;


import com.shopsphere.shopsphere.user.dto.RegisterUserRequest;
import com.shopsphere.shopsphere.user.dto.UserResponse;
import com.shopsphere.shopsphere.user.service.UserService;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;


@RestController
@RequestMapping("/api/users")
public class UserController {


    private final UserService userService;


    public UserController(UserService userService) {
        this.userService = userService;
    }


    @PostMapping
    public UserResponse createUser(@Valid @RequestBody RegisterUserRequest request) {
        return userService.createUser(request);
    }

}