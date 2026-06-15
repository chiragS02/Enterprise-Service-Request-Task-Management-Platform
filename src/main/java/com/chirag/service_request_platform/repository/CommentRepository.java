package com.chirag.service_request_platform.repository;

import com.chirag.service_request_platform.entity.Comment;
import com.chirag.service_request_platform.entity.ServiceRequest;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommentRepository extends JpaRepository<Comment, Long> {
    List<Comment> findByRequestOrderByCreatedAtAsc(ServiceRequest request);
}
