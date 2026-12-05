package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import lombok.*;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class VoucherProductId implements Serializable {
    private static final long serialVersionUID = 1L;
    @Column(name = "voucher_id", nullable = false)
    private Long voucherId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

}
