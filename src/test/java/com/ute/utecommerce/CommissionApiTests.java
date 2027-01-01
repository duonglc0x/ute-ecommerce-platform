package com.ute.utecommerce;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties={"spring.datasource.url=jdbc:h2:mem:commissions;MODE=MySQL;NON_KEYWORDS=VALUE,KEY",
        "spring.jpa.properties.hibernate.jdbc.time_zone=UTC"})
class CommissionApiTests extends WorkflowFixture {
    private static final String API = "/api/admin/commissions";

    private long create(Map<String,?> body) throws Exception {
        var result = send(admin, API, body).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).get("id").asLong();
    }

    @Test
    void bannedOwnerCannotSellButExistingParcelsRemainServiceable() throws Exception {
        place("COD");
        deliver(a);
        String user = "/api/admin/console/users/" + sellerA.getId();
        var cart = CUSTOMER + "/cart/items";
        var item = Map.of("variantId", variantA.getId(), "quantity", 1);
        send(buyer, cart, item).andExpect(status().isOk());
        done(admin, user + "/ban", REASON);
        fetch(sellerA, SELLER + "/dashboard").andExpect(status().isUnauthorized());
        fetch(buyer, CUSTOMER + "/cart").andExpect(jsonPath("$.shops[0].items[0].available").value(false));
        send(buyer, cart, item).andExpect(status().isNotFound());
        fetch(manager, MANAGER + "/shipments?status=COD_PENDING&shopId="+a.shopId())
                .andExpect(jsonPath("$.totalElements").value(1));
        done(manager, cod(a), a.cash());
        fetch(manager, MANAGER + "/shipments?status=COD_PENDING&shopId="+a.shopId())
                .andExpect(jsonPath("$.totalElements").value(0));
        done(buyer, a.customerUrl()+"/confirm-receipt", Map.of());
        assertThat(state(a)).isEqualTo("COMPLETED");
        sql.update("update shops set status='SUSPENDED' where id=?", a.shopId());
        done(admin, user + "/unban", Map.of());
        assertThat(value("select status from shops where id=?", a.shopId())).isEqualTo("SUSPENDED");
        send(buyer, cart, item).andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidSchedulesAndNonAdmins() throws Exception {
        send(manager, API, Map.of("rate", 9)).andExpect(status().isForbidden());
        fetch(sellerA, API).andExpect(status().isForbidden());
        for (var rate : new double[]{-1,100.01,0.001})
            send(admin, API, Map.of("rate", rate)).andExpect(status().isBadRequest());
        send(admin, API, Map.of("rate", 9,"effectiveFrom","2099-01-01T00:00","effectiveTo","2099-01-01T00:00"))
                .andExpect(status().isBadRequest());
        send(admin, API, Map.of("rate",9,"shopId",9999999)).andExpect(status().isNotFound());
        long category = variantA.getProduct().getCategory().getId();
        create(Map.of("rate", 0,"categoryId",category,"effectiveFrom","2099-01-01T00:00","effectiveTo","2099-02-01T00:00"));
        create(Map.of("rate",100,"categoryId",category,"effectiveFrom","2099-02-01T00:00"));
        send(admin, API, Map.of("rate",2,"categoryId",category)).andExpect(status().isConflict());
        fetch(admin, API+"?state=UPCOMING").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].state").value("UPCOMING"));
    }

    @Test
    void priorityImmutableSnapshotAndFilteredAudit() throws Exception {
        long shop = variantA.getProduct().getShop().getId();
        long category = variantA.getProduct().getCategory().getId();
        long base = create(Map.of("rate", 2));
        send(admin, API, Map.of("rate", 3)).andExpect(status().isConflict());
        create(Map.of("rate",3,"categoryId",category));
        create(Map.of("rate",5,"shopId",shop));
        var scope = Map.of("rate",10,"shopId",shop,"categoryId",category);
        long id = create(scope);
        place("COD");
        assertThat(number("select commission_amount from shop_orders where id=?", a.id())).isEqualTo(18000);
        assertThat(number("select commission_amount from shop_orders where id=?", b.id())).isEqualTo(6000);
        mvc.perform(put(API+"/"+id).header("Authorization",bearer(admin)).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("rate",15,"shopId",shop,"categoryId",category))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(15));
        fetch(admin, API+"/"+id).andExpect(jsonPath("$.state").value("EXPIRED"));
        send(admin, API+"/"+base+"/expire", Map.of()).andExpect(jsonPath("$.state").value("EXPIRED"));
        assertThat(number("select seller_revenue from shop_orders where id=?",a.id())).isEqualTo(162000);
        String logs = "/api/admin/audit-logs";
        var response = fetch(admin, logs+"?actorId="+admin.getId()+"&q=commission&action=COMMISSION_UPDATED&entityId="+id)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andReturn();
        long log = json.readTree(response.getResponse().getContentAsByteArray()).at("/items/0/id").asLong();
        fetch(admin, logs+"/"+log).andExpect(jsonPath("$.before").isNotEmpty()).andExpect(jsonPath("$.after").isNotEmpty());
        fetch(manager, logs+"/"+log).andExpect(status().isForbidden());
        fetch(manager, "/api/manager/audit-logs").andExpect(jsonPath("$.items[?(@.entityType=='COMMISSION')]").isEmpty());
        fetch(admin, logs+"?from=2027-02-01&to=2027-01-02").andExpect(status().isBadRequest());
    }
}
