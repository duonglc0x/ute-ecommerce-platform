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
public class VariantAttributeValueId implements Serializable {
    private static final long serialVersionUID = 1L;
    @Column(name = "variant_id", nullable = false)
    private Long variantId;

    @Column(name = "attribute_value_id", nullable = false)
    private Long attributeValueId;

}
