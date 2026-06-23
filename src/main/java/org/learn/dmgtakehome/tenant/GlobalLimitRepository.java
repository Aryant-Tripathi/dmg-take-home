package org.learn.dmgtakehome.tenant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GlobalLimitRepository extends JpaRepository<GlobalLimit, Long> {

    /** There is a single logical global-limit row; this returns it (lowest id) if present. */
    Optional<GlobalLimit> findTopByOrderByIdAsc();
}
