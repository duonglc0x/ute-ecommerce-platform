package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Conversation;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Conversation> findLockedById(Long id);

    Optional<Conversation> findByShop_IdAndCustomer_Id(Long shopId, Long customerId);

    Page<Conversation> findByCustomer_Id(Long customerId, Pageable pageable);

    Page<Conversation> findByShop_Id(Long shopId, Pageable pageable);
}
