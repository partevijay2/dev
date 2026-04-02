# Authentication System Upgrade & Architecture

## 1. Core Architecture (Production-Grade Authentication)
Our backend uses a **stateless** authentication mechanism suitable for microservices.
- **Asymmetric Encryption (RSA)**: We generate `RSAPrivateKey` and `RSAPublicKey`. We sign tokens with the Private Key and verify them with the Public Key.
- **HttpOnly Cookies**: Moving away from standard Authorization Headers / LocalStorage (which are vulnerable to XSS). Tokens are stored in HttpOnly cookies, making them inaccessible to client-side JavaScript.
- **Access & Refresh Tokens**:
  - `jwt_access`: Short-lived token used to access protected endpoints.
  - `jwt_refresh`: Long-lived token stored in the database (`RefreshToken` entity), used to request a new access token when it expires.

## 2. Spring Security Configuration (`SecurityConfig.java`)
Key configurations to focus on:
- `SessionCreationPolicy.STATELESS`: Ensures no session gets created on the server-side.
- `.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)`: Adds our custom `JwtFilter` into the security chain.
- CORS Configuration: `setAllowCredentials(true)` is strictly required when expecting cookies across origins/ports.

### Code Snippet: Stateless Config & CORS
```java
@Bean
public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    http
        .cors(cors -> cors.configurationSource(corsConfigurationSource()))
        .csrf(csrf -> csrf.disable()) // Disabled for stateless APIs
        .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(authz -> authz
            .requestMatchers("/api/auth/**").permitAll()
            .anyRequest().authenticated()
        )
        .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

    return http.build();
}
```

## 3. JWT Utility with RSA Keys (`JwtUtil.java`)
RSA keys are 2048-bit minimum. Tokens are generated and signed with the `privateKey` and verified with the `publicKey`.

### Code Snippet: RSA Key Pair and Signing
```java
// Signing the JWT with Private Key
public String generateAccessToken(String username) {
    return Jwts.builder()
        .subject(username)
        .issuedAt(new Date())
        .expiration(new Date(System.currentTimeMillis() + accessExpirationMs))
        .signWith(privateKey) // SIGN with Private Key
        .compact();
}

// Verifying Token with Public Key (Extracting Claims)
private Claims parseClaims(String token) {
    return Jwts.parser()
        .verifyWith(publicKey) // VERIFY with Public Key
        .build()
        .parseSignedClaims(token)
        .getPayload();
}
```

## 4. Extracting the Token from HttpOnly Cookies (`JwtFilter.java`)
Instead of reading from the standard `Authorization: Bearer <token>` header, we intercept the incoming request and pull the `jwt_access` HttpOnly cookie securely.

### Code Snippet: Reading Cookie in Filter
```java
String token = null;
if (request.getCookies() != null) {
    for (Cookie cookie : request.getCookies()) {
        if ("jwt_access".equals(cookie.getName())) {
            token = cookie.getValue();
        }
    }
}
```

## 5. Angular Refresher: HTTP Interceptors
To handle token expiry seamlessly in the frontend, an Angular interceptor checks all responses. If it catches a `401 Unauthorized` (indicating an expired `jwt_access`), it automatically requests a refresh utilizing `withCredentials: true`, then retries the originally intercepted request.

### Code Snippet: Auth Interceptor (`auth.interceptor.ts`)
```ts
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const http = inject(HttpClient);
  // Important: allow passing HttpOnly cookies automatically
  const modifiedReq = req.clone({ withCredentials: true });

  return next(modifiedReq).pipe(
    catchError((error: HttpErrorResponse) => {
      // 401 means access token expired
      if (error.status === 401 && !req.url.includes('/login')) {
        // Request a refresh, browser sends jwt_refresh cookie automatically
        return http.post('http://localhost:8080/api/auth/refresh', {}, { withCredentials: true, responseType: 'text' }).pipe(
          switchMap(() => {
            return next(modifiedReq); // Retry the failed request flawlessly
          })
        );
      }
      return throwError(() => error);
    })
  );
};
```

## 6. Interview Quick Points to Remember
- **Why HttpOnly Cookies?** Prevents Cross-Site Scripting (XSS) from reading the tokens. Normal JavaScript simply cannot see them.
- **Why RSA Keys over HMAC?** HMAC is symmetric (one shared secret). RSA is asymmetric (Private/Public Key pair); this makes it ideal when creating microservices, where an Auth Server signs the token with the private key, and Resource Servers verify it simply by fetching the public key.
- **How does the Refresh Mechanism Work?** The frontend Angular interceptor traps `401` errors and automatically triggers a silent `/refresh` POST request to the server. The browser automatically attaches the `jwt_refresh` cookie. If successful, the original request is immediately retried! It is completely transparent to the user.
- **How to Handle CSRF?** Though disabled here, in a real-world scenario if using strictly cookie-based authentication, CSRF (Cross-Site Request Forgery) protection should ideally be implemented alongside (e.g., using a CSRF synchronized matching token) although setting strict `SameSite` cookie attributes (`SameSite=Strict`) significantly mitigates CSRF.
