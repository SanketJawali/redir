package com.example.redir.dtos;

public class ErrorResponseDto extends BaseDto {
    private String errorCode;

    public ErrorResponseDto(String message, String errorCode) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }
    
}
