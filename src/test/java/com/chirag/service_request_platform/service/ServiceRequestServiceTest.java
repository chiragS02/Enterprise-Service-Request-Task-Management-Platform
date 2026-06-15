package com.chirag.service_request_platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.chirag.service_request_platform.dto.request.CreateServiceRequestDto;
import com.chirag.service_request_platform.dto.request.UpdateStatusDto;
import com.chirag.service_request_platform.entity.ServiceRequest;
import com.chirag.service_request_platform.entity.User;
import com.chirag.service_request_platform.enums.RequestStatus;
import com.chirag.service_request_platform.enums.Role;
import com.chirag.service_request_platform.exception.ForbiddenOperationException;
import com.chirag.service_request_platform.repository.CommentRepository;
import com.chirag.service_request_platform.repository.ServiceRequestRepository;
import com.chirag.service_request_platform.repository.UserRepository;
import com.chirag.service_request_platform.security.AppUserPrincipal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServiceRequestServiceTest {

    @Mock
    private ServiceRequestRepository serviceRequestRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CommentRepository commentRepository;

    @InjectMocks
    private ServiceRequestService serviceRequestService;

    @Test
    void createRequestShouldPersistOpenRequestForCurrentUser() {
        User user = new User();
        user.setId(10L);
        user.setName("User A");
        user.setRole(Role.USER);

        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(serviceRequestRepository.save(any(ServiceRequest.class))).thenAnswer(invocation -> {
            ServiceRequest request = invocation.getArgument(0);
            request.setId(101L);
            return request;
        });
        when(commentRepository.findByRequestOrderByCreatedAtAsc(any(ServiceRequest.class))).thenReturn(List.of());

        CreateServiceRequestDto dto = new CreateServiceRequestDto("Laptop Issue", "Need replacement", null);
        AppUserPrincipal principal = new AppUserPrincipal(user);

        var response = serviceRequestService.createRequest(dto, principal);

        assertThat(response.id()).isEqualTo(101L);
        assertThat(response.status()).isEqualTo(RequestStatus.OPEN);
        assertThat(response.createdById()).isEqualTo(10L);
    }

    @Test
    void userShouldNotSetRequestToRejected() {
        User user = new User();
        user.setId(10L);
        user.setName("User A");
        user.setRole(Role.USER);
        user.setEmail("a@example.com");
        user.setPassword("pass");

        ServiceRequest request = new ServiceRequest();
        request.setId(55L);
        request.setCreatedBy(user);
        request.setStatus(RequestStatus.IN_PROGRESS);

        when(serviceRequestRepository.findById(55L)).thenReturn(Optional.of(request));

        AppUserPrincipal principal = new AppUserPrincipal(user);

        assertThatThrownBy(() -> serviceRequestService.updateStatus(
                55L,
                new UpdateStatusDto(RequestStatus.REJECTED),
                principal
        )).isInstanceOf(ForbiddenOperationException.class)
                .hasMessageContaining("only mark their request as COMPLETED");
    }
}
