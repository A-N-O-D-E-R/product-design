package com.anode.designer.framing;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MockupVersionRepository extends JpaRepository<MockupVersion, Long> {

    Optional<MockupVersion> findFirstByDeliverableIdOrderByVersionDesc(long deliverableId);

    Optional<MockupVersion> findByDeliverableIdAndVersion(long deliverableId, int version);

    /** The versions, without their HTML. */
    @Query("select new com.anode.designer.framing.FramingView$MockupView(m.version, m.origin, m.createdByName, m.createdAt)"
            + " from MockupVersion m where m.deliverableId = :deliverableId order by m.version")
    List<FramingView.MockupView> versions(long deliverableId);
}
