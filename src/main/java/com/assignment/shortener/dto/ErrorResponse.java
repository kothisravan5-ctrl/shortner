package com.assignment.shortener.dto;

/** Uniform error body returned by GlobalExceptionHandler for every failure case. */
public class ErrorResponse {

    private String detail;

    public ErrorResponse() {
    }

    public ErrorResponse(String detail) {
        this.detail = detail;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }
}
