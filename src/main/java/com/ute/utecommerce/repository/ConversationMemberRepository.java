package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ConversationMember;
import com.ute.utecommerce.entity.ConversationMemberId;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationMemberRepository extends JpaRepository<ConversationMember, ConversationMemberId> {

    List<ConversationMember> findByConversation_Id(Long conversationId);

    Page<ConversationMember> findByUser_Id(Long userId, Pageable pageable);

    boolean existsByConversation_IdAndUser_Id(Long conversationId, Long userId);
}
