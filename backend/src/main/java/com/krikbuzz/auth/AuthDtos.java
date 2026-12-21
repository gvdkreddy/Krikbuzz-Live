package com.krikbuzz.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record SignupRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            @Size(max = 255, message = "Email is too long")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters")
            String password,

            @NotBlank(message = "Name is required")
            @Size(min = 1, max = 120, message = "Name must be between 1 and 120 characters")
            String name
    ) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            @NotBlank(message = "Password is required")
            String password
    ) {}

    public record UserView(Long id, String email, String name, String role) {
        public static UserView from(UserEntity entity) {
            return new UserView(entity.getId(), entity.getEmail(), entity.getName(), entity.getRole().name());
        }
    }

    public record AuthResponse(String token, UserView user) {}
}
