package com.example.redir.controllers;

import com.example.redir.services.LinkServices;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class BaseController {
    private LinkServices linkServices;

    public BaseController (LinkServices linkServices) {
        this.linkServices = linkServices;
    }

    @GetMapping("/")
    public ResponseEntity<String> home() {
        return ResponseEntity.ok("Welcome to Redir !");
    }

    @GetMapping("/{shortCode}")
    public ResponseEntity<String> redirectToLongUrl(@PathVariable String shortCode) {
        return ResponseEntity
                .status(HttpStatus.FOUND)
                .location(linkServices.getLongUrl(shortCode))
                .body("Redirecting to long URL for short code: " + shortCode);
    }

}
