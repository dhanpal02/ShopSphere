package com.shopsphere.shopsphere.auth.service;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import com.shopsphere.shopsphere.auth.dto.LoginRequest;
import com.shopsphere.shopsphere.auth.dto.LoginResponse;
import com.shopsphere.shopsphere.auth.jwt.JwtService;
import com.shopsphere.shopsphere.common.exception.InvalidCredentialsException;
import com.shopsphere.shopsphere.user.entity.User;
import com.shopsphere.shopsphere.user.repository.UserRepository;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                   BCryptPasswordEncoder passwordEncoder,
                   JwtService jwtService){

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request){

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() ->
                        new InvalidCredentialsException("Invalid email or password"));

        boolean matches =
                passwordEncoder.matches(
                        request.getPassword(),
                        user.getPassword());

        if(!matches){
            throw new InvalidCredentialsException("Invalid email or password");
        }

        String token = jwtService.generateToken(user);

        return new LoginResponse(token);

    }

}