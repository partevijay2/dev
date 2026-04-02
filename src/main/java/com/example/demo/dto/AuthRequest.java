package com.example.demo.dto;

import lombok.Data;

// Data Transfer Objects for auth requests/responses
// These are what the Angular frontend sends and receives

@Data
public class AuthRequest {
    private String username;
    private String password;
}
