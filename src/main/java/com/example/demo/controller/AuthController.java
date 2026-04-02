package com.example.demo.controller;

import com.example.demo.dto.AuthRequest;
import com.example.demo.dto.AuthResponse;
import com.example.demo.model.RefreshToken;
import com.example.demo.model.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.service.RefreshTokenService;
import com.example.demo.util.JwtUtil;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final RefreshTokenService refreshTokenService;
    
    private final long accessExpirationMs;
    private final long refreshExpirationMs;

    public AuthController(AuthenticationManager authenticationManager,
                          UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          JwtUtil jwtUtil,
                          RefreshTokenService refreshTokenService,
                          @Value("${jwt.access-expiration-ms}") long accessExpirationMs,
                          @Value("${jwt.refresh-expiration-ms}") long refreshExpirationMs) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.refreshTokenService = refreshTokenService;
        this.accessExpirationMs = accessExpirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    private ResponseCookie createCookie(String name, String value, long maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(false) // Set to true in prod with HTTPS
                .path("/")
                .maxAge(maxAge / 1000)
                .sameSite("Strict")
                .build();
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody AuthRequest request) {
        if (userRepository.existsByUsername(request.getUsername())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Username already taken");
        }
        User user = new User(request.getUsername(), passwordEncoder.encode(request.getPassword()));
        userRepository.save(user);
        return ResponseEntity.status(HttpStatus.CREATED).body("User registered successfully");
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AuthRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword())
            );
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid username or password");
        }

        User user = userRepository.findByUsername(request.getUsername()).get();
        String accessToken = jwtUtil.generateAccessToken(request.getUsername());
        RefreshToken refreshToken = refreshTokenService.createOrUpdateRefreshToken(user.getId());

        ResponseCookie accessCookie = createCookie("jwt_access", accessToken, accessExpirationMs);
        ResponseCookie refreshCookie = createCookie("jwt_refresh", refreshToken.getToken(), refreshExpirationMs);

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, accessCookie.toString())
                .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
                .body(new AuthResponse("", request.getUsername())); // We no longer send the token in the body!
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refreshToken(HttpServletRequest request) {
        String refreshTokenString = null;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if ("jwt_refresh".equals(cookie.getName())) {
                    refreshTokenString = cookie.getValue();
                }
            }
        }

        if (refreshTokenString == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Refresh token cookie is empty");
        }

        return refreshTokenService.findByToken(refreshTokenString)
                .map(refreshTokenService::verifyExpiration)
                .map(RefreshToken::getUser)
                .map(user -> {
                    String newAccessToken = jwtUtil.generateAccessToken(user.getUsername());
                    ResponseCookie newAccessCookie = createCookie("jwt_access", newAccessToken, accessExpirationMs);
                    return ResponseEntity.ok()
                            .header(HttpHeaders.SET_COOKIE, newAccessCookie.toString())
                            .body("Token refreshed successfully");
                })
                .orElse(ResponseEntity.status(HttpStatus.FORBIDDEN).body("Refresh token is not in database"));
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout() {
        // Clear cookies by setting lifespan to 0
        ResponseCookie cleanAccessCookie = createCookie("jwt_access", "", 0);
        ResponseCookie cleanRefreshCookie = createCookie("jwt_refresh", "", 0);
        
        // Try to delete refresh token from DB if user is currently authenticated
        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            String username = SecurityContextHolder.getContext().getAuthentication().getName();
            userRepository.findByUsername(username).ifPresent(user -> 
                refreshTokenService.deleteByUserId(user.getId())
            );
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cleanAccessCookie.toString())
                .header(HttpHeaders.SET_COOKIE, cleanRefreshCookie.toString())
                .body("Logged out successfully");
    }
}
