package com.krikbuzz.auth;

import com.krikbuzz.auth.AuthDtos.AuthResponse;
import com.krikbuzz.auth.AuthDtos.LoginRequest;
import com.krikbuzz.auth.AuthDtos.SignupRequest;
import com.krikbuzz.auth.AuthDtos.UserView;
import com.krikbuzz.common.ApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginThrottleService throttleService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            LoginThrottleService throttleService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.throttleService = throttleService;
    }

    @Transactional
    public AuthResponse signup(SignupRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String name = request.name().trim();
        if (name.isEmpty()) {
            throw ApiException.badRequest("INVALID_NAME", "Name must not be blank");
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists");
        }

        // Always create FAN; never accept role from client input
        UserEntity user = new UserEntity(
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                name,
                Role.FAN
        );
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists");
        }

        String token = jwtService.issueToken(user);
        return new AuthResponse(token, UserView.from(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request, String clientIp) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (throttleService.isBlocked(normalizedEmail, clientIp)) {
            throw ApiException.tooManyRequests("LOGIN_THROTTLED", "Too many failed login attempts. Try again shortly.");
        }

        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throttleService.recordFailure(normalizedEmail, clientIp);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Invalid email or password");
        }

        throttleService.clear(normalizedEmail, clientIp);
        String token = jwtService.issueToken(user);
        return new AuthResponse(token, UserView.from(user));
    }
}
