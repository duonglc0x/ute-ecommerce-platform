package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ShopBankAccount;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShopBankAccountRepository extends JpaRepository<ShopBankAccount, Long> {

    List<ShopBankAccount> findByShop_IdOrderByIsDefaultDescIdAsc(Long shopId);

    Optional<ShopBankAccount> findFirstByShop_IdOrderByIsDefaultDescIdAsc(Long shopId);

    Optional<ShopBankAccount> findByShop_IdAndBankNameAndAccountNumber(Long shopId, String bankName, String accountNumber);

    List<ShopBankAccount> findByShop_IdAndIsDefaultTrue(Long shopId);

    Optional<ShopBankAccount> findByIdAndShop_Id(Long id, Long shopId);
}
