package com.example.redir.dtos;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AuthResDto extends BaseDto {
    private Long id;
    private String token;
    private String tokenType = "Bearer";

    public AuthResDto(String message) {
        super(message);
    }
}
