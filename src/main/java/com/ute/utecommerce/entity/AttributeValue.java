package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "attribute_values", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"attribute_id", "value"}),
    @UniqueConstraint(columnNames = {"id", "attribute_id"})
})
@Getter
@Setter
@NoArgsConstructor
public class AttributeValue {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attribute_id", nullable = false)
    private Attribute attribute;

    @Column(name = "value", nullable = false, length = 255)
    private String value;

    @Column(name = "display_value", length = 255)
    private String displayValue;

}
