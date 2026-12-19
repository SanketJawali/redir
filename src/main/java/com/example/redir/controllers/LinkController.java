package com.example.redir.controllers;

import com.example.redir.dtos.NewLinkReqDto;
import com.example.redir.dtos.NewLinkResDto;
import com.example.redir.services.LinkServices;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/links")
public class LinkController {
    private final LinkServices linkServices;

    public LinkController(LinkServices linkServices) {
        this.linkServices = linkServices;
    }

    @PostMapping
    public ResponseEntity<NewLinkResDto> createShortUrl(HttpServletRequest request,
                                                        @Valid @RequestBody NewLinkReqDto newLinkReq) {
        NewLinkResDto newLinkRes = linkServices.createNewShortLink(request, newLinkReq);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(newLinkRes);
    }

    @GetMapping
    public ResponseEntity<List<NewLinkResDto>> getUserShortUrls(HttpServletRequest request) {
        return ResponseEntity.ok(linkServices.getUserShortLinks(request));
    }
}
