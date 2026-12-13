package com.mentia.supervision;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mentia.supervision.domain.SupervisionLink;
import com.mentia.supervision.domain.SupervisionLink.Status;

interface SupervisionLinkRepository extends JpaRepository<SupervisionLink, UUID> {

    long countBySupervisorIdAndStatus(UUID supervisorId, Status status);

    boolean existsBySupervisorIdAndSupervisedIdAndStatus(UUID supervisorId, UUID supervisedId, Status status);

    List<SupervisionLink> findBySupervisorIdAndStatusOrderByCreatedAtAsc(UUID supervisorId, Status status);

    List<SupervisionLink> findBySupervisedIdAndStatusOrderByCreatedAtAsc(UUID supervisedId, Status status);
}
