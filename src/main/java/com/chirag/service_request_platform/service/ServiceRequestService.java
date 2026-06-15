package com.chirag.service_request_platform.service;

import com.chirag.service_request_platform.dto.common.PageResponse;
import com.chirag.service_request_platform.dto.request.AddCommentRequest;
import com.chirag.service_request_platform.dto.request.AssignRequestDto;
import com.chirag.service_request_platform.dto.request.CommentResponse;
import com.chirag.service_request_platform.dto.request.CreateServiceRequestDto;
import com.chirag.service_request_platform.dto.request.ServiceRequestResponse;
import com.chirag.service_request_platform.dto.request.UpdateStatusDto;
import com.chirag.service_request_platform.entity.Comment;
import com.chirag.service_request_platform.entity.ServiceRequest;
import com.chirag.service_request_platform.entity.User;
import com.chirag.service_request_platform.enums.RequestStatus;
import com.chirag.service_request_platform.enums.Role;
import com.chirag.service_request_platform.exception.BadRequestException;
import com.chirag.service_request_platform.exception.ForbiddenOperationException;
import com.chirag.service_request_platform.exception.ResourceNotFoundException;
import com.chirag.service_request_platform.repository.CommentRepository;
import com.chirag.service_request_platform.repository.ServiceRequestRepository;
import com.chirag.service_request_platform.repository.UserRepository;
import com.chirag.service_request_platform.security.AppUserPrincipal;
import java.util.List;
import java.util.Objects;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServiceRequestService {

    private final ServiceRequestRepository serviceRequestRepository;
    private final UserRepository userRepository;
    private final CommentRepository commentRepository;

    public ServiceRequestService(
            ServiceRequestRepository serviceRequestRepository,
            UserRepository userRepository,
            CommentRepository commentRepository
    ) {
        this.serviceRequestRepository = serviceRequestRepository;
        this.userRepository = userRepository;
        this.commentRepository = commentRepository;
    }

    @Transactional
    @CacheEvict(cacheNames = {"requestPages", "requestById"}, allEntries = true)
    public ServiceRequestResponse createRequest(CreateServiceRequestDto dto, AppUserPrincipal currentUser) {
        User creator = getUserOrThrow(currentUser.getId());

        ServiceRequest request = new ServiceRequest();
        request.setTitle(dto.title());
        request.setDescription(dto.description());
        request.setStatus(RequestStatus.OPEN);
        request.setCreatedBy(creator);

        ServiceRequest saved = serviceRequestRepository.save(request);

        if (dto.initialComment() != null && !dto.initialComment().isBlank()) {
            Comment initialComment = new Comment();
            initialComment.setRequest(saved);
            initialComment.setCommentText(dto.initialComment());
            initialComment.setCreatedBy(creator);
            commentRepository.save(initialComment);
        }

        return toResponse(saved);
    }

    @Cacheable(
            cacheNames = "requestPages",
            key = "T(java.lang.String).format('%d|%d|%s|%s|%s|%s|%s', #page, #size, #sortBy, #sortOrder, #status, #principal.id, #principal.role)"
    )
    public PageResponse<ServiceRequestResponse> listRequests(
            int page,
            int size,
            String sortBy,
            String sortOrder,
            RequestStatus status,
            AppUserPrincipal principal
    ) {
        Sort.Direction direction = "desc".equalsIgnoreCase(sortOrder) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Pageable pageable = PageRequest.of(page, size, Sort.by(direction, normalizeSort(sortBy)));

        Specification<ServiceRequest> spec = Specification.where(null);
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (principal.getRole() == Role.USER) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("createdBy").get("id"), principal.getId()));
        }

        Page<ServiceRequest> result = serviceRequestRepository.findAll(spec, pageable);
        List<ServiceRequestResponse> content = result.getContent().stream().map(this::toResponse).toList();
        return new PageResponse<>(
                content,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.isLast()
        );
    }

    @Cacheable(cacheNames = "requestById", key = "#id + '|' + #principal.id + '|' + #principal.role")
    public ServiceRequestResponse getById(Long id, AppUserPrincipal principal) {
        ServiceRequest request = getRequestOrThrow(id);
        assertAccess(request, principal);
        return toResponse(request);
    }

    @Transactional
    @CacheEvict(cacheNames = {"requestPages", "requestById"}, allEntries = true)
    public ServiceRequestResponse assignRequest(Long requestId, AssignRequestDto dto, AppUserPrincipal principal) {
        ensureAdmin(principal);
        ServiceRequest request = getRequestOrThrow(requestId);
        User assignee = getUserOrThrow(dto.assigneeUserId());
        request.setAssignedTo(assignee);
        return toResponse(serviceRequestRepository.save(request));
    }

    @Transactional
    @CacheEvict(cacheNames = {"requestPages", "requestById"}, allEntries = true)
    public ServiceRequestResponse updateStatus(Long requestId, UpdateStatusDto dto, AppUserPrincipal principal) {
        ServiceRequest request = getRequestOrThrow(requestId);

        if (principal.getRole() == Role.ADMIN) {
            request.setStatus(dto.status());
            return toResponse(serviceRequestRepository.save(request));
        }

        boolean isOwner = Objects.equals(request.getCreatedBy().getId(), principal.getId());
        if (!isOwner) {
            throw new ForbiddenOperationException("You can only update status for your own requests");
        }

        if (dto.status() != RequestStatus.COMPLETED) {
            throw new ForbiddenOperationException("Users can only mark their request as COMPLETED");
        }
        if (request.getStatus() != RequestStatus.IN_PROGRESS) {
            throw new BadRequestException("Request must be IN_PROGRESS before marking COMPLETED");
        }

        request.setStatus(RequestStatus.COMPLETED);
        return toResponse(serviceRequestRepository.save(request));
    }

    @Transactional
    @CacheEvict(cacheNames = {"requestPages", "requestById"}, allEntries = true)
    public CommentResponse addComment(Long requestId, AddCommentRequest dto, AppUserPrincipal principal) {
        ServiceRequest request = getRequestOrThrow(requestId);
        assertAccess(request, principal);
        User creator = getUserOrThrow(principal.getId());

        Comment comment = new Comment();
        comment.setRequest(request);
        comment.setCommentText(dto.commentText());
        comment.setCreatedBy(creator);
        Comment saved = commentRepository.save(comment);
        return toCommentResponse(saved);
    }

    private String normalizeSort(String sortBy) {
        return switch (sortBy) {
            case "status" -> "status";
            case "updatedAt" -> "updatedAt";
            default -> "createdAt";
        };
    }

    private void assertAccess(ServiceRequest request, AppUserPrincipal principal) {
        if (principal.getRole() == Role.ADMIN) {
            return;
        }
        boolean isOwner = Objects.equals(request.getCreatedBy().getId(), principal.getId());
        if (!isOwner) {
            throw new ForbiddenOperationException("You are not authorized to access this request");
        }
    }

    private void ensureAdmin(AppUserPrincipal principal) {
        if (principal.getRole() != Role.ADMIN) {
            throw new ForbiddenOperationException("Only admins can perform this action");
        }
    }

    private ServiceRequest getRequestOrThrow(Long requestId) {
        return serviceRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Service request not found: " + requestId));
    }

    private User getUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

    private ServiceRequestResponse toResponse(ServiceRequest request) {
        List<CommentResponse> comments = commentRepository.findByRequestOrderByCreatedAtAsc(request)
                .stream()
                .map(this::toCommentResponse)
                .toList();
        return new ServiceRequestResponse(
                request.getId(),
                request.getTitle(),
                request.getDescription(),
                request.getStatus(),
                request.getCreatedBy().getId(),
                request.getCreatedBy().getName(),
                request.getAssignedTo() != null ? request.getAssignedTo().getId() : null,
                request.getAssignedTo() != null ? request.getAssignedTo().getName() : null,
                request.getCreatedAt(),
                request.getUpdatedAt(),
                comments
        );
    }

    private CommentResponse toCommentResponse(Comment comment) {
        return new CommentResponse(
                comment.getId(),
                comment.getCommentText(),
                comment.getCreatedBy().getId(),
                comment.getCreatedBy().getName(),
                comment.getCreatedAt()
        );
    }
}
