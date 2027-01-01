package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.entity.*;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface CustomerAccountRepository extends Repository<Order, Long> {
    @Query("""
            select o from Order o where o.user.id = :actor
              and (:status is null or exists (
                select s.id from ShopOrder s where s.order = o
                  and (s.status = :status or (:status = PROCESSING and s.status = CONFIRMED))))
              and (:q = '' or locate(lower(:q),lower(o.orderCode)) > 0 or exists (
                select i.id from OrderItem i where i.shopOrder.order = o and
                  (locate(lower(:q),lower(i.productName)) > 0 or locate(lower(:q),lower(i.shopOrder.shopOrderCode)) > 0)))
            order by o.createdAt desc, o.id desc
            """)
    Page<Order> purchases(Long actor, ShopOrderStatus status, String q, Pageable page);

    @Query("select s from ShopOrder s join fetch s.shop where s.order.id in :orderIds order by s.id")
    List<ShopOrder> parcels(List<Long> orderIds);

    @Query("select i from OrderItem i where i.shopOrder.id in :shopOrderIds order by i.id")
    List<OrderItem> lines(List<Long> shopOrderIds);

    @Query("select s from Shipment s join fetch s.provider where s.shopOrder.id in :shopOrderIds")
    List<Shipment> shipments(List<Long> shopOrderIds);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Notification n set n.isRead = true, n.readAt = :now where n.user.id = :actor and n.isRead = false")
    void markRead(Long actor, LocalDateTime now);
}
