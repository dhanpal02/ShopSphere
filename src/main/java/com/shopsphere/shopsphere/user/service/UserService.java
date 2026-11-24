package com.shopsphere.shopsphere.user.service;

import com.shopsphere.shopsphere.common.exception.UserAlreadyExistsException;
import com.shopsphere.shopsphere.user.dto.RegisterUserRequest;
import com.shopsphere.shopsphere.user.dto.UserResponse;
import com.shopsphere.shopsphere.user.entity.User;
import com.shopsphere.shopsphere.user.entity.UserRole;
import com.shopsphere.shopsphere.user.repository.UserRepository;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;

    public UserService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public UserResponse createUser(RegisterUserRequest request) {

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new UserAlreadyExistsException(
                    "User with email " + request.getEmail()
                            + " already exists");
        }

        User user = new User();

        user.setName(request.getName());
        user.setEmail(request.getEmail());

        user.setPassword(
                passwordEncoder.encode(request.getPassword()));

        // Every newly registered account starts as a normal user.
        user.setRole(UserRole.USER);

        User savedUser = userRepository.save(user);

        UserResponse response = new UserResponse();

        response.setId(savedUser.getId());
        response.setName(savedUser.getName());
        response.setEmail(savedUser.getEmail());

        return response;
    }
}