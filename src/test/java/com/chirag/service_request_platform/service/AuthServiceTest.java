package com.chirag.service_request_platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.chirag.service_request_platform.dto.auth.AuthResponse;
import com.chirag.service_request_platform.dto.auth.SignupRequest;
import com.chirag.service_request_platform.entity.User;
import com.chirag.service_request_platform.enums.Role;
import com.chirag.service_request_platform.exception.BadRequestException;
import com.chirag.service_request_platform.repository.UserRepository;
import com.chirag.service_request_platform.security.AppUserPrincipal;
import com.chirag.service_request_platform.security.JwtService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    @Test
    void signupShouldCreateNewUserAndReturnToken() {
        SignupRequest request = new SignupRequest("John", "john@example.com", "password123", Role.USER);
        when(userRepository.existsByEmail("john@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(1L);
            return user;
        });
        when(jwtService.generateToken(any(AppUserPrincipal.class))).thenReturn("jwt-token");

        AuthResponse response = authService.signup(request);

        assertThat(response.token()).isEqualTo("jwt-token");
        assertThat(response.userId()).isEqualTo(1L);
        assertThat(response.role()).isEqualTo(Role.USER);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        org.mockito.Mockito.verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getPassword()).isEqualTo("encoded");
    }

    @Test
    void signupShouldFailWhenEmailExists() {
        when(userRepository.existsByEmail("john@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.signup(
                new SignupRequest("John", "john@example.com", "password123", Role.USER))
        ).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Email already registered");
    }
}
