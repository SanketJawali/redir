package com.example.redir.dtos;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.validator.constraints.URL;

@Getter
@Setter
public class NewLinkReqDto {
    @URL(message = "Long URL must be a valid URL.")
    @NotNull(message = "Long URL is required.")
    private String longUrl;
}
