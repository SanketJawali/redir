package com.example.redir.dtos;

public class BaseDto {
    private String message;

    public BaseDto(String message) {
        this.message = message;
    }
    public BaseDto() {}

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
