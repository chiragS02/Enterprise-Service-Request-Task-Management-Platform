package com.chirag.service_request_platform.controller;

import com.chirag.service_request_platform.dto.common.PageResponse;
import com.chirag.service_request_platform.dto.request.AddCommentRequest;
import com.chirag.service_request_platform.dto.request.AssignRequestDto;
import com.chirag.service_request_platform.dto.request.CommentResponse;
import com.chirag.service_request_platform.dto.request.CreateServiceRequestDto;
import com.chirag.service_request_platform.dto.request.ServiceRequestResponse;
import com.chirag.service_request_platform.dto.request.UpdateStatusDto;
import com.chirag.service_request_platform.enums.RequestStatus;
import com.chirag.service_request_platform.security.AppUserPrincipal;
import com.chirag.service_request_platform.service.ServiceRequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/requests")
public class ServiceRequestController {

    private final ServiceRequestService serviceRequestService;

    public ServiceRequestController(ServiceRequestService serviceRequestService) {
        this.serviceRequestService = serviceRequestService;
    }

    @PostMapping
    public ResponseEntity<ServiceRequestResponse> create(
            @Valid @RequestBody CreateServiceRequestDto dto,
            @AuthenticationPrincipal AppUserPrincipal principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(serviceRequestService.createRequest(dto, principal));
    }

    @GetMapping
    public ResponseEntity<PageResponse<ServiceRequestResponse>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortOrder,
            @RequestParam(required = false) RequestStatus status,
            @AuthenticationPrincipal AppUserPrincipal principal
    ) {
        return ResponseEntity.ok(serviceRequestService.listRequests(page, size, sortBy, sortOrder, status, principal));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ServiceRequestResponse> getById(
            @PathVariable Long id,
            @AuthenticationPrincipal AppUserPrincipal principal
    ) {
        return ResponseEntity.ok(serviceRequestService.getById(id, principal));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ServiceRequestResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateStatusDto dto,
            @AuthenticationPrincipal AppUserPrincipal principal
    ) {
        return ResponseEntity.ok(serviceRequestService.updateStatus(id, dto, principal));
    }

    @PatchMapping("/{id}/assign")
    public ResponseEntity<ServiceRequestResponse> assign(
            @PathVariable Long id,
            @Valid @RequestBody AssignRequestDto dto,
            @AuthenticationPrincipal AppUserPrincipal principal
    ) {
        return ResponseEntity.ok(serviceRequestService.assignRequest(id, dto, principal));
    }

    @PostMapping("/{id}/comments")
    public ResponseEntity<CommentResponse> addComment(
            @PathVariable Long id,
            @Valid @RequestBody AddCommentRequest dto,
            @AuthenticationPrincipal AppUserPrincipal principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(serviceRequestService.addComment(id, dto, principal));
    }
}
