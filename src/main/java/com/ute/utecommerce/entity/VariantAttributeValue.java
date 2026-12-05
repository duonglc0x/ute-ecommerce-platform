package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "variant_attribute_values", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"variant_id", "attribute_id"})
})
@Getter
@Setter
@NoArgsConstructor
public class VariantAttributeValue {
    @EmbeddedId
    private VariantAttributeValueId id = new VariantAttributeValueId();

    @MapsId("variantId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Column(name = "attribute_id", nullable = false)
    private Long attributeId;

    // Database also checks (attribute_value_id, attribute_id) as a composite FK.
    @MapsId("attributeValueId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attribute_value_id", nullable = false)
    private AttributeValue attributeValue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attribute_id", insertable = false, updatable = false)
    private Attribute attribute;

}
