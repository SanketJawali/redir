package com.example.redir.services;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.redir.dtos.AuthResDto;
import com.example.redir.dtos.LoginReqDto;
import com.example.redir.dtos.RegistrationReqDto;
import com.example.redir.models.User;
import com.example.redir.repositories.UserRepository;

import java.util.Locale;

@Service
public class AuthService {
    private final PasswordEncoder passwordEncoder;
    private final UserRepository userRepository;
    private final JwtService jwtService;

    public AuthService(PasswordEncoder passwordEncoder, UserRepository userRepository, JwtService jwtService) {
        this.passwordEncoder = passwordEncoder;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    public AuthResDto createUser(RegistrationReqDto registrationReq) {
        String email = normalizeEmail(registrationReq.getEmail());
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }

        User user = new User();
        user.setUsername(registrationReq.getUsername());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(registrationReq.getPassword()));

        User savedUser = userRepository.save(user);

        AuthResDto response = new AuthResDto("User registered successfully");
        response.setId(savedUser.getId());
        response.setToken(jwtService.createToken(savedUser.getEmail()));

        return response;
    }

    public AuthResDto login(LoginReqDto loginReq) {
        String email = normalizeEmail(loginReq.getEmail());
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (!passwordEncoder.matches(loginReq.getPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        AuthResDto response = new AuthResDto("Login successful");
        response.setId(user.getId());
        response.setToken(jwtService.createToken(user.getEmail()));
        return response;
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
