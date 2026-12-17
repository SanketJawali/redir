package com.example.redir.controllers;

import com.example.redir.dtos.RegistrationReqDto;
import com.example.redir.dtos.AuthResDto;
import com.example.redir.dtos.LoginReqDto;
import com.example.redir.services.AuthService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResDto> register(@Valid @RequestBody RegistrationReqDto req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.createUser(req));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResDto> login(@Valid @RequestBody LoginReqDto req) {
        return ResponseEntity.ok(authService.login(req));
    }
}
