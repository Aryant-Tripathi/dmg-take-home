package org.learn.dmgtakehome.security;

import org.learn.dmgtakehome.common.error.ApiException;
import org.learn.dmgtakehome.security.dto.LoginRequest;
import org.learn.dmgtakehome.security.dto.LoginResponse;
import org.learn.dmgtakehome.user.AppUser;
import org.learn.dmgtakehome.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(AppUserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request) {
        AppUser user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new ApiException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Invalid credentials"));
        if (!user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        JwtService.IssuedToken token = jwtService.issue(user);
        return new LoginResponse(token.token(), user.getRole(), user.getTenantId(), token.expiresAt());
    }
}
